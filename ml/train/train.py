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
import csv
import json
import sys
import time
from pathlib import Path
from typing import Optional

import numpy as np

from ml.landmarks.normalize import FEATURE_DIM, FORMAT_VERSION
from ml.train.data import (EXTRA_AUGMENTS, NO_EVENT, Dataset, load_dataset, make_batch, read_label_map,
                           split_by_user, without_pose)
from ml.train.metrics import (confusion, per_class_accuracy, pick_class_thresholds, pick_threshold,
                              verification_row, verification_table)


def _keras():
    import keras  # импорт здесь, чтобы --help работал без TensorFlow
    return keras


class BatchGenerator:
    """Каждую эпоху новые аугментации. Возвращает keras.utils.PyDataset."""

    @staticmethod
    def create(data: Dataset, frames: int, batch_size: int, seed: int, pose_dropout: float = 0.0,
               extra=(), one_hot: int = 0, class_weights: Optional[np.ndarray] = None):
        """one_hot: число классов, если потере нужны метки one-hot (сглаживание, фокальная);
        class_weights: вес примера по его классу (--class-weight)."""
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
                x = make_batch([data.sequences[j] for j in idx], frames, self.rng, pose_dropout, extra)
                y = data.labels[idx]
                if one_hot:
                    y = np.eye(one_hot, dtype=np.float32)[y]
                if class_weights is not None:
                    return x, y, class_weights[data.labels[idx]]
                return x, y

            def on_epoch_end(self):
                self.rng.shuffle(self.order)

        return _Gen()


def parse_class_values(items: list[str], classes: list[str], flag: str) -> dict[str, float]:
    """["Щ=2", "Ё=1.5"] -> {"Щ": 2.0, "Ё": 1.5}. Неизвестный класс или число — ValueError."""
    result = {}
    for item in items:
        name, sep, value = item.partition("=")
        if not sep or name not in classes:
            raise ValueError(f"{flag}: класса {name!r} нет в данных (нужно КЛАСС=ЧИСЛО)")
        result[name] = float(value)
    return result


def make_loss(label_smoothing: float = 0.0, focal_gamma: float = 0.0):
    """Потеря и метрика точности. Без сглаживания и фокальной — как раньше (sparse),
    иначе метки подаются one-hot. Возвращает (loss, metric, нужен_ли_one_hot)."""
    keras = _keras()
    if focal_gamma > 0:
        loss = keras.losses.CategoricalFocalCrossentropy(alpha=1.0, gamma=focal_gamma,
                                                         label_smoothing=label_smoothing)
    elif label_smoothing > 0:
        loss = keras.losses.CategoricalCrossentropy(label_smoothing=label_smoothing)
    else:
        return keras.losses.SparseCategoricalCrossentropy(), "accuracy", False
    return loss, keras.metrics.CategoricalAccuracy(name="accuracy"), True


def sign_ids_extra(label_map: Optional[Path], classes: list[str]) -> dict:
    """{"sign_ids": {класс: signId}} из колонки sign_id карты меток, если она есть.
    Распознаватели сопоставляют классы по gloss_ru, лишнее поле они пропускают."""
    if label_map is None:
        return {}
    rows = csv.DictReader(label_map.read_text(encoding="utf-8").splitlines())
    ids = {r["word"]: r["sign_id"] for r in rows if r.get("sign_id")}
    return {"sign_ids": {c: ids[c] for c in classes if c in ids}} if ids else {}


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


def evaluate_and_save(model, data: Dataset, val: Dataset, eval_set: Dataset, eval_name: str, out: Path,
                      frames: int, max_false_accept: float, max_pair_false_accept: float,
                      class_thresholds: dict[str, float], auto_class_thresholds: Optional[float],
                      max_own_drop: float, labels_extra: dict, metrics_extra: dict) -> dict:
    """Проверка на eval_set, выбор порогов, экспорт model.tflite, labels.json, metrics.json, confusion.png.

    Общая для обучения (train.py) и ансамбля (ensemble.py). labels_extra: arch, pose_optional;
    auto_class_thresholds: подобрать свои пороги на val (люди вне обучения), см. pick_class_thresholds.
    """
    class_thresholds = dict(class_thresholds)
    probs = predict(model, eval_set, frames)
    # Тот же тест, но как будто плеч в кадре не было (камера близко).
    no_pose = Dataset([without_pose(x) for x in eval_set.sequences], eval_set.labels, eval_set.users,
                      eval_set.is_train, eval_set.ids, eval_set.classes)
    probs_no_pose = predict(model, no_pose, frames)
    accuracy_no_pose = float((probs_no_pose.argmax(1) == eval_set.labels).mean())
    accuracy = float((probs.argmax(1) == eval_set.labels).mean())
    targets = [i for i, c in enumerate(data.classes) if c != NO_EVENT]
    table = verification_table(probs, eval_set.labels, targets, classes=data.classes)
    table_no_pose = verification_table(probs_no_pose, eval_set.labels, targets, classes=data.classes)
    chosen = pick_threshold(table, max_false_accept, max_pair_false_accept)
    if auto_class_thresholds is not None and len(val):
        picked = pick_class_thresholds(predict(model, val, frames), val.labels, targets,
                                       chosen["threshold"], auto_class_thresholds, max_own_drop)
        for i, t in picked.items():
            class_thresholds.setdefault(data.classes[i], t)
    with_class_thresholds = None
    if class_thresholds:
        per_class = np.full(len(data.classes), chosen["threshold"])
        for name, t in class_thresholds.items():
            per_class[data.classes.index(name)] = t
        with_class_thresholds = verification_row(probs, eval_set.labels, targets, per_class, data.classes)

    tflite_path = out / "model.tflite"
    size = export_tflite(model, tflite_path)
    sample = make_batch(eval_set.sequences[:32], frames)
    max_diff = check_tflite(tflite_path, sample, probs[:len(sample)])

    labels = {
        "format_version": FORMAT_VERSION,
        "feature_dim": FEATURE_DIM,
        "frames": frames,
        "resample": "nearest",
        "classes": data.classes,
        "no_event": NO_EVENT if NO_EVENT in data.classes else None,
        "threshold": chosen["threshold"],
        # arch и pose_optional: обучена ли модель работать без плеч в кадре (камера близко).
        # Распознаватель тогда может спрашивать модель и без позы, иначе просит отодвинуться.
        **labels_extra,
    }
    if class_thresholds:
        labels["class_thresholds"] = class_thresholds
    (out / "labels.json").write_text(json.dumps(labels, ensure_ascii=False, indent=2), encoding="utf-8")
    metrics = {
        "eval_set": eval_name,
        "accuracy": accuracy,
        **metrics_extra,
        "verification": table,
        "chosen_threshold": chosen,
        "class_thresholds": class_thresholds,
        "verification_with_class_thresholds": with_class_thresholds,
        "per_class_accuracy": per_class_accuracy(probs, eval_set.labels, data.classes),
        "accuracy_without_pose": accuracy_no_pose,
        "verification_without_pose": table_no_pose,
        "tflite_bytes": size,
        "tflite_max_abs_diff": max_diff,
    }
    (out / "metrics.json").write_text(json.dumps(metrics, ensure_ascii=False, indent=2), encoding="utf-8")
    save_confusion_png(confusion(probs, eval_set.labels, len(data.classes)), data.classes, out / "confusion.png")

    timing = f"  (обучение {metrics_extra['train_minutes']} мин, эпох {metrics_extra['epochs_run']})" \
        if "train_minutes" in metrics_extra else ""
    print(f"\nТочность на {eval_name}: {accuracy:.1%}{timing}")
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
    if with_class_thresholds:
        print(f"Свои пороги {class_thresholds}: засчитано своих {with_class_thresholds['accept']:.1%}, "
              f"чужих {with_class_thresholds['false_accept']:.2%}, худшая пара "
              f"{with_class_thresholds['worst_pair']:.0%} {with_class_thresholds['worst_pair_name']}")
    print(f"TFLite: {size / 1024:.0f} КБ, расхождение с Keras {max_diff:.2e}")
    print(f"Сохранено в {out}")
    return metrics


def main(argv: Optional[list[str]] = None) -> int:
    for stream in (sys.stdout, sys.stderr):
        if hasattr(stream, "reconfigure"):
            stream.reconfigure(encoding="utf-8", errors="replace")

    parser = argparse.ArgumentParser(description="Обучить классификатор жестов и сохранить TFLite")
    parser.add_argument("--landmarks", type=Path, nargs="+", required=True,
                        help="папка с .npy от ml.landmarks.extract (можно несколько, первая важнее)")
    parser.add_argument("--annotations", type=Path, required=True, help="annotations.tsv / .csv датасета")
    parser.add_argument("--out", type=Path, required=True, help="папка для модели и метрик")
    parser.add_argument("--frames", type=int, default=32, help="длина входа модели в кадрах")
    parser.add_argument("--epochs", type=int, default=80)
    parser.add_argument("--batch-size", type=int, default=64)
    parser.add_argument("--lr", type=float, default=2e-3)
    parser.add_argument("--width", type=int, default=128)
    parser.add_argument("--arch", choices=["v1", "v2"], default="v2",
                        help="v1: точки и скорости; v2: плюс форма кисти (углы пальцев, расстояния)")
    parser.add_argument("--pose-dropout", type=float, default=0.3,
                        help="доля примеров «без плеч в кадре» при обучении (камера близко)")
    parser.add_argument("--augment", nargs="?", const=",".join(EXTRA_AUGMENTS), default="",
                        metavar="warp,drop,jitter",
                        help="ещё аугментации: warp — разная скорость частей жеста, drop — потеря кисти "
                             "в кадрах, jitter — дрожание точек и пальцев. Без списка — все. "
                             "По умолчанию выкл., старые прогоны повторяются")
    parser.add_argument("--label-smoothing", type=float, default=0.0,
                        help="сглаживание меток: модель меньше уверена в похожих буквах (например 0.1)")
    parser.add_argument("--focal-gamma", type=float, default=0.0,
                        help="фокальная потеря: больше внимания трудным примерам (например 2). 0 — обычная")
    parser.add_argument("--class-weight", action="append", default=[], metavar="КЛАСС=ВЕС",
                        help="вес примеров класса в потере, например Щ=2 (можно несколько раз)")
    parser.add_argument("--auto-class-thresholds", type=float, default=None, metavar="ДОЛЯ",
                        help="подобрать на валидации свои пороги для букв, в которые похожая буква "
                             "проходит чаще ДОЛИ (например 0.3); результат в class_thresholds")
    parser.add_argument("--max-own-drop", type=float, default=0.1,
                        help="для --auto-class-thresholds: насколько реже можно засчитывать свои")
    parser.add_argument("--val-fraction", type=float, default=0.1, help="доля train-людей под валидацию")
    parser.add_argument("--split-seed", type=int, default=None,
                        help="зерно деления train/val (по умолчанию = --seed). Одно и то же у моделей "
                             "ансамбля, чтобы валидация была общей и честной")
    parser.add_argument("--max-false-accept", type=float, default=0.02,
                        help="для выбора порога: чужой жест в среднем проходит не чаще этого")
    parser.add_argument("--max-pair-false-accept", type=float, default=0.6,
                        help="для выбора порога: самая похожая чужая буква проходит не чаще этого")
    parser.add_argument("--class-threshold", action="append", default=[], metavar="КЛАСС=ПОРОГ",
                        help="свой порог для класса в labels.json, например Щ=0.3 (можно несколько раз)")
    parser.add_argument("--label-map", type=Path, default=None,
                        help="CSV word,slovo_label[,sign_id]: взять только эти метки и назвать нашими словами "
                             "(ml/datasets/slovo_words.csv); sign_id попадёт в labels.json")
    parser.add_argument("--test-users", type=Path, default=None,
                        help="JSON со списком user_id: они тест, остальные обучение (вместо колонки train)")
    parser.add_argument("--exclude-users", type=Path, default=None,
                        help="JSON со списком user_id: их видео не брать совсем (например, тест слов при предобучении)")
    parser.add_argument("--init-from", type=Path, default=None,
                        help="model.keras предобученной модели той же архитектуры: взять все веса, кроме слоя классов")
    parser.add_argument("--limit", type=int, default=None, help="взять только первые N видео (для проверки)")
    parser.add_argument("--seed", type=int, default=0)
    args = parser.parse_args(argv)
    extra = tuple(p for p in args.augment.split(",") if p)
    if set(extra) - set(EXTRA_AUGMENTS):
        parser.error(f"--augment: можно только {','.join(EXTRA_AUGMENTS)}")

    keras = _keras()
    keras.utils.set_random_seed(args.seed)
    args.out.mkdir(parents=True, exist_ok=True)

    mapping = read_label_map(args.label_map) if args.label_map else None
    data = load_dataset(args.landmarks, args.annotations, limit=args.limit, label_map=mapping)
    print(f"Видео: {len(data)}, классов: {len(data.classes)}. Пропущено: {data.skipped}")
    if args.exclude_users:
        excluded = json.loads(args.exclude_users.read_text(encoding="utf-8"))
        data = data.subset(~np.isin(data.users, excluded))
        print(f"Без людей из {args.exclude_users}: осталось {len(data)} видео")
    if args.test_users:
        data.is_train = ~np.isin(data.users, json.loads(args.test_users.read_text(encoding="utf-8")))
    if len(data) == 0:
        print("Нет данных: проверьте --landmarks и --annotations", file=sys.stderr)
        return 1
    try:
        class_thresholds = parse_class_values(args.class_threshold, data.classes, "--class-threshold")
        weights_by_name = parse_class_values(args.class_weight, data.classes, "--class-weight")
    except ValueError as e:
        print(e, file=sys.stderr)
        return 1
    class_weights = None
    if weights_by_name:
        class_weights = np.ones(len(data.classes), dtype=np.float32)
        for name, w in weights_by_name.items():
            class_weights[data.classes.index(name)] = w

    train_all, test = data.subset(data.is_train), data.subset(~data.is_train)
    val_mask = split_by_user(train_all.users, args.val_fraction,
                             args.seed if args.split_seed is None else args.split_seed)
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
    loss, accuracy_metric, one_hot = make_loss(args.label_smoothing, args.focal_gamma)
    model.compile(
        optimizer=keras.optimizers.AdamW(schedule, weight_decay=1e-4),
        loss=loss,
        metrics=[accuracy_metric],
    )
    model.summary(print_fn=lambda s, **_: print(s))

    x_val = make_batch(val.sequences, args.frames)
    y_val = np.eye(len(data.classes), dtype=np.float32)[val.labels] if one_hot else val.labels
    started = time.time()
    history = model.fit(
        BatchGenerator.create(train, args.frames, args.batch_size, args.seed, args.pose_dropout, extra,
                              one_hot=len(data.classes) if one_hot else 0, class_weights=class_weights),
        validation_data=(x_val, y_val),
        epochs=args.epochs,
        callbacks=[keras.callbacks.EarlyStopping("val_accuracy", patience=20, restore_best_weights=True,
                                                 mode="max")],
        verbose=2,
    )
    minutes = (time.time() - started) / 60

    model.save(args.out / "model.keras")
    eval_set = test if len(test) else val
    evaluate_and_save(
        model, data, val, eval_set, "test" if len(test) else "val", args.out, args.frames,
        max_false_accept=args.max_false_accept, max_pair_false_accept=args.max_pair_false_accept,
        class_thresholds=class_thresholds, auto_class_thresholds=args.auto_class_thresholds,
        max_own_drop=args.max_own_drop, labels_extra={"arch": args.arch, "pose_optional": args.pose_dropout > 0,
                                                **sign_ids_extra(args.label_map, data.classes)},
        metrics_extra={
            "videos": {"train": len(train), "val": len(val), "test": len(test)},
            "skipped": data.skipped,
            "best_val_accuracy": float(max(history.history["val_accuracy"])),
            "epochs_run": len(history.history["loss"]),
            "train_minutes": round(minutes, 1),
            "args": {k: str(v) for k, v in vars(args).items()},
        },
    )
    return 0


if __name__ == "__main__":
    sys.exit(main())
