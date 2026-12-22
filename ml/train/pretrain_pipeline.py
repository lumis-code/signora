"""Б10: предобучение на всех классах Bukva + Slovo, дообучение на словах, ансамбль, сравнение с b8-best.

Шаги (каждый — обычная команда из ml/README.md, лог `<prefix>-<шаг>.log`):
1. проверка: в разметке предобучения нет ни одного человека теста слов;
2. предобучение (`train.py`, все классы, без людей теста) -> `<prefix>-pre`;
3. дообучение на 13 словах + no_event для каждого зерна (`--init-from`, все слои, кроме последнего) -> `<prefix>-ls-sN`;
4. ансамбль зёрен в одну TFLite (`ensemble.py`) -> `<prefix>-best`;
5. `compare_words` против b8-best (= words_v2, прежняя модель слов) на тех же людях -> `<prefix>-best/compare.json`
   и вывод «ставить или нет» по критерию плана (см. verdict).

Готовые шаги пропускаются (есть model.keras / compare.json), поэтому после обрыва можно запустить ту же
команду ещё раз. `--dry-run` только печатает команды.

    python -m ml.train.pretrain_pipeline --prefix ml/runs/b10 --pre-epochs 100 --width 128 --seeds 1 2
"""

from __future__ import annotations

import argparse
import json
import os
import subprocess
import sys
import time
from pathlib import Path
from typing import Optional

from ml.datasets.slovo_words import check_no_users, read_rows

LANDMARKS = Path("ml/data/landmarks")
SLOVO_ANN = Path("ml/data/raw/slovo/annotations.csv")
LABEL_MAP = Path("ml/datasets/slovo_words.csv")
TEST_USERS = Path("ml/runs/b8/words_v1_test_users.json")
PRETRAIN_ANN = Path("ml/runs/b10/pretrain_annotations.tsv")
BASELINE = "b8-best=ml/runs/b8-best"


def plan(prefix: Path, seeds: list[int], pre_epochs: int, width: int, pre_lr: float,
         pretrain_ann: Path = PRETRAIN_ANN, test_users: Path = TEST_USERS,
         landmarks: Path = LANDMARKS, baseline: str = BASELINE,
         limit: Optional[int] = None, ft_epochs: Optional[int] = None) -> list[tuple[str, Path, list[str]]]:
    """Шаги пайплайна: (имя, файл «шаг готов», аргументы python -m ...).

    limit и ft_epochs — только для пробного прогона (мало видео, мало эпох)."""
    common = ["--arch", "v2", "--pose-dropout", "0.3", "--width", str(width)]
    words = ["--landmarks", str(landmarks / "slovo"), "--annotations", str(SLOVO_ANN),
             "--label-map", str(LABEL_MAP), "--test-users", str(test_users)]
    pre = Path(f"{prefix}-pre")
    runs = [Path(f"{prefix}-ls-s{s}") for s in seeds]
    best = Path(f"{prefix}-best")
    lim = ["--limit", str(limit)] if limit else []

    steps = [("pretrain", pre / "model.keras",
              ["ml.train.train", "--landmarks", str(landmarks / "bukva"), str(landmarks / "slovo"),
               "--annotations", str(pretrain_ann), "--exclude-users", str(test_users), *common,
               "--epochs", str(pre_epochs), "--lr", str(pre_lr), "--seed", "1", "--out", str(pre), *lim])]
    for s, run in zip(seeds, runs):
        steps.append((f"finetune-s{s}", run / "model.keras",
                      ["ml.train.train", *words, *common, "--label-smoothing", "0.1",
                       "--init-from", str(pre / "model.keras"), "--seed", str(s), "--out", str(run),
                       *(["--epochs", str(ft_epochs)] if ft_epochs else [])]))
    steps.append(("ensemble", best / "model.keras",
                  ["ml.train.ensemble", "--runs", *map(str, runs), *words,
                   "--max-pair-false-accept", "0.4", "--out", str(best)]))
    models = [f"--model={baseline}", f"--model={best.name}={best}"]
    steps.append(("compare", best / "compare.json",
                  ["ml.train.compare_words", *words, *models, "--out", str(best / "compare.json")]))
    return steps


def verdict(compare: dict, baseline: str, new: str) -> tuple[bool, list[str]]:
    """Критерий плана Б10: новая модель лучше по точности слов и «своих засчитано» при пороге модели
    и не хуже по «чужим засчитано» и худшей паре (тоже при пороге модели). (ставить?, строки отчёта)."""
    b, n = compare["models"][baseline], compare["models"][new]
    bo, no = b["own_threshold"], n["own_threshold"]
    checks = [
        ("точность слов", b["word_accuracy"], n["word_accuracy"], n["word_accuracy"] > b["word_accuracy"]),
        ("своих засчитано", bo["accept"], no["accept"], no["accept"] > bo["accept"]),
        ("чужих засчитано", bo["false_accept"], no["false_accept"], no["false_accept"] <= bo["false_accept"]),
        ("худшая пара", bo["worst_pair"], no["worst_pair"], no["worst_pair"] <= bo["worst_pair"]),
    ]
    lines = [f"порог модели: {baseline} {bo['threshold']}, {new} {no['threshold']}"]
    lines += [f"{name}: {baseline} {x:.2%} -> {new} {y:.2%} {'ок' if ok else 'ХУЖЕ'}" for name, x, y, ok in checks]
    return all(ok for *_, ok in checks), lines


def check_pretrain_annotations(path: Path, test_users: Path) -> int:
    """Число видео в разметке; ValueError, если в ней есть кто-то из людей теста."""
    rows = read_rows(path)
    check_no_users(rows, json.loads(Path(test_users).read_text(encoding="utf-8")))
    return len(rows)


def run_step(name: str, module_args: list[str], log: Path) -> None:
    env = {**os.environ, "PYTHONIOENCODING": "utf-8", "TF_CPP_MIN_LOG_LEVEL": "2"}
    started = time.time()
    print(f"[{time.strftime('%H:%M')}] {name}: python -m {' '.join(module_args)}  (лог {log})", flush=True)
    with log.open("w", encoding="utf-8") as f:
        code = subprocess.call([sys.executable, "-m", *module_args], stdout=f, stderr=subprocess.STDOUT, env=env)
    if code != 0:
        raise RuntimeError(f"шаг {name} упал (код {code}), см. {log}")
    print(f"[{time.strftime('%H:%M')}] {name}: готово за {(time.time() - started) / 60:.1f} мин", flush=True)


def main(argv: Optional[list[str]] = None) -> int:
    for stream in (sys.stdout, sys.stderr):
        if hasattr(stream, "reconfigure"):
            stream.reconfigure(encoding="utf-8", errors="replace")
    parser = argparse.ArgumentParser(description="Б10: предобучение на Bukva + Slovo, дообучение на словах")
    parser.add_argument("--prefix", type=Path, default=Path("ml/runs/b10"),
                        help="начало имён папок: <prefix>-pre, <prefix>-ls-sN, <prefix>-best")
    parser.add_argument("--seeds", type=int, nargs="+", default=[1, 2])
    parser.add_argument("--pre-epochs", type=int, default=100)
    parser.add_argument("--pre-lr", type=float, default=2e-3)
    parser.add_argument("--width", type=int, default=128, help="ширина модели (одна у предобучения и дообучения)")
    parser.add_argument("--pretrain-annotations", type=Path, default=PRETRAIN_ANN)
    parser.add_argument("--test-users", type=Path, default=TEST_USERS)
    parser.add_argument("--landmarks", type=Path, default=LANDMARKS, help="папка с bukva/ и slovo/")
    parser.add_argument("--limit", type=int, default=None, help="пробный прогон: первые N видео предобучения")
    parser.add_argument("--ft-epochs", type=int, default=None, help="пробный прогон: эпохи дообучения")
    parser.add_argument("--dry-run", action="store_true", help="только напечатать команды")
    args = parser.parse_args(argv)

    try:
        n = check_pretrain_annotations(args.pretrain_annotations, args.test_users)
    except ValueError as e:
        print(f"Разметка предобучения {args.pretrain_annotations}: {e}", file=sys.stderr)
        return 1
    print(f"Разметка предобучения: {n} видео, людей теста нет")

    steps = plan(args.prefix, args.seeds, args.pre_epochs, args.width, args.pre_lr, args.pretrain_annotations,
                 args.test_users, args.landmarks, limit=args.limit, ft_epochs=args.ft_epochs)
    for name, done, module_args in steps:
        if args.dry_run:
            print(f"{name}: python -m {' '.join(module_args)}")
            continue
        if done.exists():
            print(f"{name}: уже готово ({done}), пропускаю")
            continue
        try:
            run_step(name, module_args, Path(f"{args.prefix}-{name}.log"))
        except RuntimeError as e:
            print(e, file=sys.stderr)
            return 1
    if args.dry_run:
        return 0

    best = Path(f"{args.prefix}-best")
    compare = json.loads((best / "compare.json").read_text(encoding="utf-8"))
    ok, lines = verdict(compare, BASELINE.split("=")[0], best.name)
    print("\n".join(lines))
    print("Вывод: ЛУЧШЕ b8-best, можно ставить" if ok else "Вывод: не лучше b8-best, не ставим")
    return 0


if __name__ == "__main__":
    sys.exit(main())
