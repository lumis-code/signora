"""Сравнить несколько готовых моделей (model.tflite + labels.json) на одних и тех же тестовых видео.

Для Б8: words_v1 из recognition/ против новых моделей на людях, которых не видела ни одна из них.
Классы сопоставляются по имени (gloss_ru). Если у модели есть класс, которого нет в тесте
(у words_v1 «нет» и «спасибо»), его вероятность в точность не идёт: правильный ответ ищем только
среди классов теста. Засчитано своих и чужих — как в приложении: score = вероятность цели.

    python -m ml.train.compare_words --landmarks ml/data/landmarks/slovo \
        --annotations ml/data/raw/slovo/annotations.csv --label-map ml/datasets/slovo_words.csv \
        --test-users ml/runs/words_v1_test_users.json \
        --model words_v1=recognition/src/main/assets/models/words_v1 --model b8=ml/runs/b8-best/model \
        --out ml/runs/b8-compare.json

--model ИМЯ=ПУТЬ: ПУТЬ без расширения, рядом ПУТЬ.tflite и ПУТЬ.labels.json, или папка run
(model.tflite и labels.json).
"""

from __future__ import annotations

import argparse
import json
import sys
from pathlib import Path
from typing import Optional

import numpy as np

from ml.train.data import NO_EVENT, Dataset, load_dataset, read_label_map, resample_nearest
from ml.train.metrics import THRESHOLDS, per_class_accuracy, pick_threshold, verification_row, verification_table


def model_files(path: Path) -> tuple[Path, Path]:
    """(tflite, labels.json) для папки run или для пути без расширения (как в recognition/)."""
    if path.is_dir():
        return path / "model.tflite", path / "labels.json"
    return path.with_suffix(".tflite"), path.with_suffix(".labels.json")


def run_tflite(tflite: Path, windows: np.ndarray) -> np.ndarray:
    import tensorflow as tf

    interp = tf.lite.Interpreter(model_path=str(tflite))
    interp.allocate_tensors()
    inp, out = interp.get_input_details()[0], interp.get_output_details()[0]
    probs = []
    for w in windows:
        interp.set_tensor(inp["index"], w[None].astype(np.float32))
        interp.invoke()
        probs.append(interp.get_tensor(out["index"])[0].copy())
    return np.array(probs)


def project(probs: np.ndarray, model_classes: list[str], classes: list[str]) -> np.ndarray:
    """Вероятности модели в порядке классов теста; класса нет у модели — 0."""
    out = np.zeros((len(probs), len(classes)), dtype=np.float64)
    for j, c in enumerate(classes):
        if c in model_classes:
            out[:, j] = probs[:, model_classes.index(c)]
    return out


def evaluate(probs: np.ndarray, test: Dataset, own_threshold: float, max_false_accept: float,
             max_pair_false_accept: float) -> dict:
    """Метрики на тесте: точность среди классов теста, таблица порогов, выбранный порог и свой порог модели."""
    targets = [i for i, c in enumerate(test.classes) if c != NO_EVENT]
    thresholds = sorted(set(THRESHOLDS) | {own_threshold})
    table = verification_table(probs, test.labels, targets, thresholds, test.classes)
    chosen = pick_threshold(table, max_false_accept, max_pair_false_accept)
    own = verification_row(probs, test.labels, targets, np.full(len(test.classes), own_threshold), test.classes)
    words = np.isin(test.labels, targets)
    pred = probs.argmax(1)
    return {
        "accuracy": float((pred == test.labels).mean()),
        "word_accuracy": float((pred[words] == test.labels[words]).mean()),
        "per_class_accuracy": per_class_accuracy(probs, test.labels, test.classes),
        "verification": table,
        "chosen_threshold": chosen,
        "own_threshold": {"threshold": own_threshold, **own},
    }


def main(argv: Optional[list[str]] = None) -> int:
    for stream in (sys.stdout, sys.stderr):
        if hasattr(stream, "reconfigure"):
            stream.reconfigure(encoding="utf-8", errors="replace")
    parser = argparse.ArgumentParser(description="Сравнить модели на одних тестовых видео")
    parser.add_argument("--landmarks", type=Path, required=True)
    parser.add_argument("--annotations", type=Path, required=True)
    parser.add_argument("--label-map", type=Path, required=True)
    parser.add_argument("--test-users", type=Path, required=True, help="JSON со списком user_id теста")
    parser.add_argument("--model", action="append", required=True, metavar="ИМЯ=ПУТЬ")
    parser.add_argument("--max-false-accept", type=float, default=0.02)
    parser.add_argument("--max-pair-false-accept", type=float, default=0.6)
    parser.add_argument("--out", type=Path, default=None, help="куда сохранить JSON с метриками")
    args = parser.parse_args(argv)

    data = load_dataset(args.landmarks, args.annotations, label_map=read_label_map(args.label_map))
    users = json.loads(args.test_users.read_text(encoding="utf-8"))
    test = data.subset(np.isin(data.users, users))
    print(f"Тест: {len(test)} видео, {len(set(test.users.tolist()))} человек, классов {len(test.classes)}")
    if len(test) == 0:
        print("Нет тестовых видео", file=sys.stderr)
        return 1

    results = {"test_videos": len(test), "test_users": len(set(test.users.tolist())),
               "classes": test.classes, "models": {}}
    for item in args.model:
        name, sep, path = item.partition("=")
        if not sep:
            parser.error(f"--model нужно в виде ИМЯ=ПУТЬ, а не {item}")
        tflite, labels_path = model_files(Path(path))
        labels = json.loads(labels_path.read_text(encoding="utf-8"))
        windows = np.stack([resample_nearest(x, labels["frames"]) for x in test.sequences])
        probs = project(run_tflite(tflite, windows), labels["classes"], test.classes)
        r = evaluate(probs, test, float(labels["threshold"]), args.max_false_accept, args.max_pair_false_accept)
        results["models"][name] = {"tflite": str(tflite), **r}
        c, o = r["chosen_threshold"], r["own_threshold"]
        print(f"\n{name}: точность {r['accuracy']:.1%}, по словам {r['word_accuracy']:.1%}")
        print(f"  выбранный порог {c['threshold']}: своих {c['accept']:.1%}, чужих {c['false_accept']:.2%}, "
              f"худшая пара {c['worst_pair']:.0%} {c['worst_pair_name']}")
        print(f"  порог модели {o['threshold']}: своих {o['accept']:.1%}, чужих {o['false_accept']:.2%}, "
              f"худшая пара {o['worst_pair']:.0%} {o['worst_pair_name']}")
        worst = sorted(r["per_class_accuracy"].items(), key=lambda kv: kv[1])[:4]
        print("  хуже всего:", ", ".join(f"{k} {v:.0%}" for k, v in worst))
    if args.out:
        args.out.parent.mkdir(parents=True, exist_ok=True)
        args.out.write_text(json.dumps(results, ensure_ascii=False, indent=2), encoding="utf-8")
        print(f"\nСохранено в {args.out}")
    return 0


if __name__ == "__main__":
    sys.exit(main())
