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

Для букв (Б9) карта меток не нужна: без --label-map классы — метки разметки как есть, без --test-users
тест — видео с train = False. Свои пороги классов (class_thresholds в labels.json, как Щ=0.3 у alphabet_v2)
учитываются в строке «порог модели», как в приложении.

Проверка по частям людей (кросс-проверка): --model ИМЯ=ПУТЬ@люди.json — модель отвечает только за видео
этих людей; одно ИМЯ можно указать несколько раз с разными частями, вместе они должны покрыть весь тест
(каждое видео предсказывает модель, которая этого человека не видела):

    --model b9-cv=ml/runs/b9-f0@ml/runs/b9/fold0_users.json --model b9-cv=ml/runs/b9-f1@ml/runs/b9/fold1_users.json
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


def parse_model(item: str) -> tuple[str, Path, Optional[Path]]:
    """"ИМЯ=ПУТЬ" или "ИМЯ=ПУТЬ@люди.json" -> (имя, путь, люди или None)."""
    name, sep, rest = item.partition("=")
    if not sep or not name or not rest:
        raise ValueError(f"--model нужно в виде ИМЯ=ПУТЬ[@люди.json], а не {item}")
    path, at, users = rest.partition("@")
    return name, Path(path), (Path(users) if at else None)


def evaluate(probs: np.ndarray, test: Dataset, own_threshold: float, max_false_accept: float,
             max_pair_false_accept: float, class_thresholds: Optional[dict[str, float]] = None) -> dict:
    """Метрики на тесте: точность среди классов теста, таблица порогов, выбранный порог и свой порог модели
    (с её class_thresholds, если они есть)."""
    targets = [i for i, c in enumerate(test.classes) if c != NO_EVENT]
    thresholds = sorted(set(THRESHOLDS) | {own_threshold})
    table = verification_table(probs, test.labels, targets, thresholds, test.classes)
    chosen = pick_threshold(table, max_false_accept, max_pair_false_accept)
    per_class = np.full(len(test.classes), own_threshold)
    for c, t in (class_thresholds or {}).items():
        if c in test.classes:
            per_class[test.classes.index(c)] = t
    own = verification_row(probs, test.labels, targets, per_class, test.classes)
    words = np.isin(test.labels, targets)
    pred = probs.argmax(1)
    return {
        "accuracy": float((pred == test.labels).mean()),
        "word_accuracy": float((pred[words] == test.labels[words]).mean()),
        "per_class_accuracy": per_class_accuracy(probs, test.labels, test.classes),
        "verification": table,
        "chosen_threshold": chosen,
        "own_threshold": {"threshold": own_threshold, "class_thresholds": dict(class_thresholds or {}), **own},
    }


def main(argv: Optional[list[str]] = None) -> int:
    for stream in (sys.stdout, sys.stderr):
        if hasattr(stream, "reconfigure"):
            stream.reconfigure(encoding="utf-8", errors="replace")
    parser = argparse.ArgumentParser(description="Сравнить модели на одних тестовых видео")
    parser.add_argument("--landmarks", type=Path, nargs="+", required=True,
                        help="папки с .npy (если видео есть в нескольких, берётся из первой)")
    parser.add_argument("--annotations", type=Path, required=True)
    parser.add_argument("--label-map", type=Path, default=None, help="карта меток (слова); без неё метки как есть")
    parser.add_argument("--test-users", type=Path, default=None,
                        help="JSON со списком user_id теста; без него тест — видео с train = False")
    parser.add_argument("--model", action="append", required=True, metavar="ИМЯ=ПУТЬ[@люди.json]")
    parser.add_argument("--max-false-accept", type=float, default=0.02)
    parser.add_argument("--max-pair-false-accept", type=float, default=0.6)
    parser.add_argument("--out", type=Path, default=None, help="куда сохранить JSON с метриками")
    args = parser.parse_args(argv)

    data = load_dataset(args.landmarks, args.annotations,
                        label_map=read_label_map(args.label_map) if args.label_map else None)
    if args.test_users:
        test = data.subset(np.isin(data.users, json.loads(args.test_users.read_text(encoding="utf-8"))))
    else:
        test = data.subset(~data.is_train)
    print(f"Тест: {len(test)} видео, {len(set(test.users.tolist()))} человек, классов {len(test.classes)}")
    if len(test) == 0:
        print("Нет тестовых видео", file=sys.stderr)
        return 1

    results = {"test_videos": len(test), "test_users": len(set(test.users.tolist())),
               "classes": test.classes, "models": {}}
    groups: dict[str, list[tuple[Path, Optional[Path]]]] = {}
    for item in args.model:
        try:
            name, path, users_file = parse_model(item)
        except ValueError as e:
            parser.error(str(e))
        groups.setdefault(name, []).append((path, users_file))
    for name, parts in groups.items():
        probs = np.full((len(test), len(test.classes)), np.nan)
        tflites, part_labels = [], []
        for path, users_file in parts:
            tflite, labels_path = model_files(path)
            labels = json.loads(labels_path.read_text(encoding="utf-8"))
            part_labels.append(labels)
            mask = np.ones(len(test), dtype=bool) if users_file is None else \
                np.isin(test.users, json.loads(users_file.read_text(encoding="utf-8")))
            if not np.isnan(probs[mask]).all():
                print(f"{name}: части людей пересекаются", file=sys.stderr)
                return 1
            if mask.any():
                windows = np.stack([resample_nearest(test.sequences[i], labels["frames"])
                                    for i in np.flatnonzero(mask)])
                probs[mask] = project(run_tflite(tflite, windows), labels["classes"], test.classes)
            tflites.append(str(tflite))
        if np.isnan(probs).any():
            print(f"{name}: части людей не покрывают весь тест", file=sys.stderr)
            return 1
        # Порог модели — по первой части; у частей кросс-проверки он может различаться.
        first = part_labels[0]
        if any((lb["threshold"], lb.get("class_thresholds")) != (first["threshold"], first.get("class_thresholds"))
               for lb in part_labels):
            print(f"{name}: у частей разные пороги, «порог модели» — по первой части", file=sys.stderr)
        r = evaluate(probs, test, float(first["threshold"]), args.max_false_accept, args.max_pair_false_accept,
                     first.get("class_thresholds"))
        results["models"][name] = {"tflite": tflites[0] if len(tflites) == 1 else tflites, **r}
        c, o = r["chosen_threshold"], r["own_threshold"]
        print(f"\n{name}: точность {r['accuracy']:.1%}, без no_event {r['word_accuracy']:.1%}")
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
