"""Ансамбль: несколько обученных моделей в одной TFLite, выход — среднее их вероятностей.

Вход и выход те же, что у одной модели: (1, frames, 204) -> вероятности классов, телефону ничего
менять не нужно. Модели должны быть обучены на одних классах и с одним числом кадров.

    python -m ml.train.ensemble --runs ml/runs/a ml/runs/b --landmarks ml/data/landmarks/bukva \
        --annotations ml/data/raw/bukva/annotations.tsv --out ml/runs/ens

Валидация для --auto-class-thresholds честная, только если модели обучены с одним
--split-seed (тогда её люди не попали в обучение ни одной модели). Укажите тот же --split-seed.
"""

from __future__ import annotations

import argparse
import json
import sys
from pathlib import Path
from typing import Optional

import numpy as np

from ml.train.data import load_dataset, read_label_map, split_by_user


def build_ensemble(models: list, name: str = "ensemble"):
    """Одна модель Keras: общий вход, среднее выходов. Слои моделей общие, не копируются."""
    import keras
    from keras import layers

    if not models:
        raise ValueError("нужна хотя бы одна модель")
    shapes = {tuple(m.input_shape[1:]) for m in models}
    outputs = {m.output_shape[-1] for m in models}
    if len(shapes) != 1 or len(outputs) != 1:
        raise ValueError(f"модели не совпадают по входу {shapes} или числу классов {outputs}")
    inputs = keras.Input(shape=models[0].input_shape[1:], name="landmarks")
    # Свои имена: у моделей из train.py одно и то же имя, а внутри ансамбля они должны различаться.
    members = [keras.Model(m.inputs, m.output, name=f"member_{i}") for i, m in enumerate(models)]
    probs = [m(inputs) for m in members]
    out = probs[0] if len(probs) == 1 else layers.Average(name="probs")(probs)
    return keras.Model(inputs, out, name=name)


def main(argv: Optional[list[str]] = None) -> int:
    for stream in (sys.stdout, sys.stderr):
        if hasattr(stream, "reconfigure"):
            stream.reconfigure(encoding="utf-8", errors="replace")

    parser = argparse.ArgumentParser(description="Собрать ансамбль моделей в одну TFLite и проверить")
    parser.add_argument("--runs", type=Path, nargs="+", required=True,
                        help="папки обучения (model.keras и labels.json внутри)")
    parser.add_argument("--landmarks", type=Path, nargs="+", required=True, help="как в train.py")
    parser.add_argument("--annotations", type=Path, required=True)
    parser.add_argument("--out", type=Path, required=True)
    parser.add_argument("--val-fraction", type=float, default=0.1)
    parser.add_argument("--split-seed", type=int, default=None,
                        help="зерно деления train/val, как у моделей (нужно для --auto-class-thresholds)")
    parser.add_argument("--max-false-accept", type=float, default=0.02)
    parser.add_argument("--max-pair-false-accept", type=float, default=0.6)
    parser.add_argument("--auto-class-thresholds", type=float, default=None, metavar="ДОЛЯ")
    parser.add_argument("--label-map", type=Path, default=None, help="как в train.py (слова из Slovo)")
    parser.add_argument("--test-users", type=Path, default=None, help="как в train.py: эти люди тест")
    parser.add_argument("--max-own-drop", type=float, default=0.1)
    args = parser.parse_args(argv)
    if args.auto_class_thresholds is not None and args.split_seed is None:
        parser.error("--auto-class-thresholds нужен --split-seed, общий у всех моделей ансамбля")

    import keras

    import ml.train.model  # noqa: F401  регистрирует слои модели для загрузки
    from ml.train.train import evaluate_and_save, sign_ids_extra

    labels = [json.loads((r / "labels.json").read_text(encoding="utf-8")) for r in args.runs]
    if any(lb["classes"] != labels[0]["classes"] or lb["frames"] != labels[0]["frames"] for lb in labels):
        print("Модели обучены на разных классах или числе кадров", file=sys.stderr)
        return 1
    models = [keras.models.load_model(r / "model.keras") for r in args.runs]
    model = build_ensemble(models)

    data = load_dataset(args.landmarks, args.annotations,
                        label_map=read_label_map(args.label_map) if args.label_map else None)
    if args.test_users:
        data.is_train = ~np.isin(data.users, json.loads(args.test_users.read_text(encoding="utf-8")))
    if data.classes != labels[0]["classes"]:
        print("Классы в данных не совпадают с моделями", file=sys.stderr)
        return 1
    train_all, test = data.subset(data.is_train), data.subset(~data.is_train)
    # Без общего --split-seed валидации нет: её люди были в обучении какой-то из моделей.
    val_mask = split_by_user(train_all.users, args.val_fraction, args.split_seed) \
        if args.split_seed is not None else np.zeros(len(train_all), dtype=bool)
    val = train_all.subset(val_mask)
    if len(test) == 0:
        print("Нет тестовых видео (колонка train)", file=sys.stderr)
        return 1

    args.out.mkdir(parents=True, exist_ok=True)
    model.save(args.out / "model.keras")
    evaluate_and_save(
        model, data, val, test, "test", args.out, labels[0]["frames"],
        max_false_accept=args.max_false_accept, max_pair_false_accept=args.max_pair_false_accept,
        class_thresholds={}, auto_class_thresholds=args.auto_class_thresholds, max_own_drop=args.max_own_drop,
        labels_extra={"arch": labels[0].get("arch", "v2"),
                      "pose_optional": all(lb.get("pose_optional", False) for lb in labels),
                      "ensemble": len(models), **sign_ids_extra(args.label_map, data.classes)},
        metrics_extra={"runs": [str(r) for r in args.runs], "videos": {"val": len(val), "test": len(test)},
                       "args": {k: str(v) for k, v in vars(args).items()}},
    )
    return 0


if __name__ == "__main__":
    sys.exit(main())
