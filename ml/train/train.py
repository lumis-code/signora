"""Обучение классификатора жестов на .npy из ml/landmarks и экспорт в TFLite.

Запуск из корня репозитория:

    python -m ml.train.train --landmarks ml/data/landmarks/bukva \
        --annotations ml/data/raw/bukva/annotations.tsv --out ml/runs/bukva-v1

В --out появятся:
    model.keras         модель Keras (продолжить обучение, проверить)
    model.tflite        модель для телефона (float32)
    labels.json         классы, число кадров, рекомендуемый порог
    metrics.json        точность и таблица «засчитано / чужой прошёл» по порогам
    confusion.png       какие буквы путаются
"""

from __future__ import annotations

import argparse
import json
import sys
import time
from pathlib import Path
from typing import Optional

import numpy as np

from ml.landmarks.normalize import FEATURE_DIM, FORMAT_VERSION
from ml.train.data import NO_EVENT, Dataset, load_dataset, make_batch, split_by_user, without_pose
from ml.train.metrics import confusion, per_class_accuracy, pick_threshold, verification_table


def _keras():
    import keras  # импорт здесь, чтобы --help работал без TensorFlow
    return keras


class BatchGenerator:
    """Каждую эпоху новые аугментации. Возвращает keras.utils.PyDataset."""

    @staticmethod
    def create(data: Dataset, frames: int, batch_size: int, seed: int, pose_dropout: float = 0.0):
        keras = _keras()

        class _Gen(keras.utils.PyDataset):
            def __init__(self):
                super().__init__()
                self.rng = np.random.default_rng(seed)
                self.order = np.arange(len(data))
                self.on_epoch_end()

            def __len__(self):
                return int(np.ceil(len(data) / batch_size))

            def __getitem__(self, i):
                idx = self.order[i * batch_size:(i + 1) * batch_size]
                x = make_batch([data.sequences[j] for j in idx], frames, self.rng, pose_dropout)
                return x, data.labels[idx]

            def on_epoch_end(self):
                self.rng.shuffle(self.order)

        return _Gen()


def predict(model, data: Dataset, frames: int) -> np.ndarray:
    x = make_batch(data.sequences, frames)
    return model.predict(x, batch_size=256, verbose=0)


def export_tflite(model, path: Path) -> int:
    import tensorflow as tf

    converter = tf.lite.TFLiteConverter.from_keras_model(model)
    blob = converter.convert()
    path.write_bytes(blob)
    return len(blob)


def check_tflite(path: Path, x: np.ndarray, expected: np.ndarray) -> float:
    """Модель для телефона должна давать те же вероятности, что и Keras."""
    import tensorflow as tf

    interp = tf.lite.Interpreter(model_path=str(path))
    interp.allocate_tensors()
    inp, out = interp.get_input_details()[0], interp.get_output_details()[0]
    diffs = []
    for i in range(len(x)):
        interp.set_tensor(inp["index"], x[i:i + 1].astype(np.float32))
        interp.invoke()
        diffs.append(np.abs(interp.get_tensor(out["index"])[0] - expected[i]).max())
    return float(max(diffs)) if diffs else 0.0


def save_confusion_png(matrix: np.ndarray, classes: list[str], path: Path) -> None:
    try:
        import matplotlib
        matplotlib.use("Agg")
        import matplotlib.pyplot as plt
    except ImportError:
        return
    norm = matrix / np.maximum(matrix.sum(1, keepdims=True), 1)
    fig, ax = plt.subplots(figsize=(10, 9))
    ax.imshow(norm, cmap="Blues", vmin=0, vmax=1)
    ax.set_xticks(range(len(classes)), classes, fontsize=7, rotation=90)
    ax.set_yticks(range(len(classes)), classes, fontsize=7)
    ax.set_xlabel("предсказано")
    ax.set_ylabel("на самом деле")
    for i in range(len(classes)):
        for j in range(len(classes)):
            if matrix[i, j] and i != j:
                ax.text(j, i, matrix[i, j], ha="center", va="center", fontsize=6, color="crimson")
    fig.tight_layout()
    fig.savefig(path, dpi=110)
    plt.close(fig)


def main(argv: Optional[list[str]] = None) -> int:
    for stream in (sys.stdout, sys.stderr):
        if hasattr(stream, "reconfigure"):
            stream.reconfigure(encoding="utf-8", errors="replace")

    parser = argparse.ArgumentParser(description="Обучить классификатор жестов и сохранить TFLite")
    parser.add_argument("--landmarks", type=Path, required=True, help="папка с .npy от ml.landmarks.extract")
    parser.add_argument("--annotations", type=Path, nargs="+", required=True,
                        help="annotations.tsv / .csv датасета; можно несколько (первый задаёт классы и тест)")
    parser.add_argument("--out", type=Path, required=True, help="папка для модели и метрик")
    parser.add_argument("--frames", type=int, default=32, help="длина входа модели в кадрах")
    parser.add_argument("--epochs", type=int, default=80)
    parser.add_argument("--batch-size", type=int, default=64)
    parser.add_argument("--lr", type=float, default=2e-3)
    parser.add_argument("--width", type=int, default=128)
    parser.add_argument("--arch", choices=["v1", "v2", "v3"], default="v2",
                        help="v1: точки и скорости; v2: плюс форма кисти (углы пальцев, расстояния); "
                             "v3: плюс движение кисти за 4 и 8 кадров")
    parser.add_argument("--pose-dropout", type=float, default=0.3,
                        help="доля примеров «без плеч в кадре» при обучении (камера близко)")
    parser.add_argument("--val-fraction", type=float, default=0.1, help="доля train-людей под валидацию")
    parser.add_argument("--max-false-accept", type=float, default=0.02,
                        help="для выбора порога: чужой жест в среднем проходит не чаще этого")
    parser.add_argument("--max-pair-false-accept", type=float, default=0.6,
                        help="для выбора порога: самая похожая чужая буква проходит не чаще этого")
    parser.add_argument("--label-map", type=Path, default=None,
                        help="CSV word,slovo_label: обучать только на этих жестах под нашими словами "
                             "(ml/datasets/words_ch2.csv)")
    parser.add_argument("--test-fraction", type=float, default=None,
                        help="не брать train/test из разметки, а отложить в тест эту долю людей "
                             "(одних и тех же при любом --seed). Для слов Slovo: там деление не по людям")
    parser.add_argument("--init-from", type=Path, default=None,
                        help="model.keras предобученной модели той же архитектуры: взять все слои, кроме последнего")
    parser.add_argument("--exclude-users", type=Path, default=None,
                        help="test_users.json другого запуска: видео этих людей не брать совсем "
                             "(чтобы предобучение не видело тест модели слов)")
    parser.add_argument("--limit", type=int, default=None, help="взять только первые N видео (для проверки)")
    parser.add_argument("--seed", type=int, default=0)
    args = parser.parse_args(argv)

    keras = _keras()
    keras.utils.set_random_seed(args.seed)
    args.out.mkdir(parents=True, exist_ok=True)

    data = load_dataset(args.landmarks, args.annotations, limit=args.limit, label_map=args.label_map)
    print(f"Видео: {len(data)}, классов: {len(data.classes)}. Пропущено: {data.skipped}")
    if len(data) == 0:
        print("Нет данных: проверьте --landmarks и --annotations", file=sys.stderr)
        return 1

    if args.exclude_users:
        excluded = set(json.loads(args.exclude_users.read_text(encoding="utf-8")))
        data = data.subset(~np.isin(data.users, list(excluded)))
        print(f"Без людей из {args.exclude_users}: осталось {len(data)} видео")
    if args.test_fraction:
        data.is_train = ~split_by_user(data.users, args.test_fraction, seed=12345)
    train_all, test = data.subset(data.is_train), data.subset(~data.is_train)
    val_mask = split_by_user(train_all.users, args.val_fraction, args.seed)
    train, val = train_all.subset(~val_mask), train_all.subset(val_mask)
    print(f"train {len(train)}, val {len(val)}, test {len(test)} (деление по людям)")
    if len(train) == 0 or len(val) == 0:
        print("Слишком мало данных для train/val", file=sys.stderr)
        return 1

    from ml.train.model import build_model  # тянет TensorFlow, поэтому импорт здесь

    model = build_model(len(data.classes), frames=args.frames, width=args.width, arch=args.arch)
    if args.init_from:
        from ml.train.model import transfer_weights
        copied = transfer_weights(keras.models.load_model(args.init_from), model)
        print(f"Веса из {args.init_from}: {copied} слоёв")
    steps = int(np.ceil(len(train) / args.batch_size)) * args.epochs
    schedule = keras.optimizers.schedules.CosineDecay(args.lr, decay_steps=steps, alpha=0.05)
    model.compile(
        optimizer=keras.optimizers.AdamW(schedule, weight_decay=1e-4),
        loss=keras.losses.SparseCategoricalCrossentropy(),
        metrics=["accuracy"],
    )
    model.summary(print_fn=lambda s, **_: print(s))

    x_val = make_batch(val.sequences, args.frames)
    started = time.time()
    history = model.fit(
        BatchGenerator.create(train, args.frames, args.batch_size, args.seed, args.pose_dropout),
        validation_data=(x_val, val.labels),
        epochs=args.epochs,
        callbacks=[keras.callbacks.EarlyStopping("val_accuracy", patience=20, restore_best_weights=True,
                                                 mode="max")],
        verbose=2,
    )
    minutes = (time.time() - started) / 60

    model.save(args.out / "model.keras")
    (args.out / "test_users.json").write_text(
        json.dumps(sorted(set(test.users.tolist())), ensure_ascii=False), encoding="utf-8")
    eval_set = test if len(test) else val
    eval_name = "test" if len(test) else "val"
    probs = predict(model, eval_set, args.frames)
    # Тот же тест, но как будто плеч в кадре не было (камера близко).
    no_pose = Dataset([without_pose(x) for x in eval_set.sequences], eval_set.labels, eval_set.users,
                      eval_set.is_train, eval_set.ids, eval_set.classes)
    probs_no_pose = predict(model, no_pose, args.frames)
    accuracy_no_pose = float((probs_no_pose.argmax(1) == eval_set.labels).mean())
    accuracy = float((probs.argmax(1) == eval_set.labels).mean())
    # Точность только на первом датасете: так модели с добавленными данными сравнимы со старыми.
    main = eval_set.source == 0
    accuracy_main = float((probs.argmax(1)[main] == eval_set.labels[main]).mean()) if main.any() else accuracy
    targets = [i for i, c in enumerate(data.classes) if c != NO_EVENT]
    table = verification_table(probs, eval_set.labels, targets, classes=data.classes)
    table_no_pose = verification_table(probs_no_pose, eval_set.labels, targets, classes=data.classes)
    chosen = pick_threshold(table, args.max_false_accept, args.max_pair_false_accept)

    tflite_path = args.out / "model.tflite"
    size = export_tflite(model, tflite_path)
    sample = make_batch(eval_set.sequences[:32], args.frames)
    max_diff = check_tflite(tflite_path, sample, probs[:len(sample)])

    labels = {
        "format_version": FORMAT_VERSION,
        "feature_dim": FEATURE_DIM,
        "frames": args.frames,
        "resample": "nearest",
        "classes": data.classes,
        "no_event": NO_EVENT if NO_EVENT in data.classes else None,
        "threshold": chosen["threshold"],
        "arch": args.arch,
        # Обучена ли модель работать без плеч в кадре (камера близко). Распознаватель
        # тогда может спрашивать модель и без позы, иначе просит отодвинуться.
        "pose_optional": args.pose_dropout > 0,
    }
    (args.out / "labels.json").write_text(json.dumps(labels, ensure_ascii=False, indent=2), encoding="utf-8")
    metrics = {
        "eval_set": eval_name,
        "videos": {"train": len(train), "val": len(val), "test": len(test)},
        "skipped": data.skipped,
        "accuracy": accuracy,
        "accuracy_first_dataset": accuracy_main,
        "best_val_accuracy": float(max(history.history["val_accuracy"])),
        "epochs_run": len(history.history["loss"]),
        "train_minutes": round(minutes, 1),
        "verification": table,
        "chosen_threshold": chosen,
        "per_class_accuracy": per_class_accuracy(probs, eval_set.labels, data.classes),
        "accuracy_without_pose": accuracy_no_pose,
        "verification_without_pose": table_no_pose,
        "tflite_bytes": size,
        "tflite_max_abs_diff": max_diff,
        "args": {k: str(v) for k, v in vars(args).items()},
    }
    (args.out / "metrics.json").write_text(json.dumps(metrics, ensure_ascii=False, indent=2), encoding="utf-8")
    save_confusion_png(confusion(probs, eval_set.labels, len(data.classes)), data.classes, args.out / "confusion.png")

    print(f"\nТочность на {eval_name}: {accuracy:.1%}  (обучение {minutes:.1f} мин, эпох {metrics['epochs_run']})")
    print("Порог | засчитано своих | прошло чужих (среднее) | худшая пара")
    for r in table:
        mark = "  <- выбран" if r is chosen else ""
        print(f"{r['threshold']:5.2f} | {r['accept']:15.1%} | {r['false_accept']:22.2%} | "
              f"{r['worst_pair']:4.0%} {r['worst_pair_name']}{mark}")
    worst = sorted(metrics["per_class_accuracy"].items(), key=lambda kv: kv[1])[:5]
    print("Хуже всего:", ", ".join(f"{c} {a:.0%}" for c, a in worst))
    no_pose_row = next(r for r in table_no_pose if r["threshold"] == chosen["threshold"])
    print(f"Без плеч в кадре: точность {accuracy_no_pose:.1%}, при пороге {chosen['threshold']} "
          f"засчитано своих {no_pose_row['accept']:.1%}, худшая пара {no_pose_row['worst_pair']:.0%}")
    print(f"TFLite: {size / 1024:.0f} КБ, расхождение с Keras {max_diff:.2e}")
    print(f"Сохранено в {args.out}")
    return 0


if __name__ == "__main__":
    sys.exit(main())
