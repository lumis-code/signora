"""Буквы дактиля в Slovo и общая разметка Bukva + Slovo для модели букв (Б9).

Буквы в Slovo — классы из одной заглавной буквы А–Я и Ё (33 класса по 20 видео). Строчная «я» —
слово (местоимение, см. slovo_words.py), это не буква. Класс в labels.json — сама буква, как в Bukva.

Slovo и Bukva собраны одной командой, поэтому буквы пересекаются:
- часть видео букв Slovo — те же видео Bukva (тот же attachment_id и та же метка): их не берём,
  они уже есть в Bukva;
- люди почти те же: user_id в обоих датасетах общие.

Тест — люди, которых не видели модели Б2/Б3 и bukva-v2: тест Bukva (колонка train = False)
и люди букв Slovo, которых нет в Bukva вовсе. Колонка train в Slovo делит видео, а не людей,
поэтому её не используем.

    # attachment_id новых видео букв Slovo (не из Bukva), для extract.py --ids
    python -m ml.datasets.slovo_letters ids --slovo ml/data/raw/slovo/annotations.csv \
        --bukva ml/data/raw/bukva/annotations.tsv --out ids.txt
    # разметки: общая (тест — люди теста), тест Bukva, тест букв Slovo, деление теста на части
    python -m ml.datasets.slovo_letters split --slovo ml/data/raw/slovo/annotations.csv \
        --bukva ml/data/raw/bukva/annotations.tsv --out ml/runs/b9 --folds 2
"""

from __future__ import annotations

import argparse
import csv
import json
import sys
from pathlib import Path
from typing import Optional

import numpy as np

from ml.datasets.slovo_words import read_rows
from ml.train.data import RSL_ALPHABET, split_by_user

LETTERS = frozenset(RSL_ALPHABET)
COLUMNS = ["attachment_id", "text", "user_id", "train", "source"]


def is_letter(label: str) -> bool:
    """Метка Slovo — буква дактиля: ровно одна заглавная буква А–Я или Ё. Строчная «я» — слово."""
    return label in LETTERS


def letter_rows(slovo_rows: list[dict]) -> list[dict]:
    return [r for r in slovo_rows if is_letter(r["text"])]


def bukva_duplicates(slovo_rows: list[dict], bukva_rows: list[dict]) -> set[str]:
    """attachment_id букв Slovo, которые есть в Bukva. Метка у них должна совпадать, иначе ValueError."""
    bukva = {r["attachment_id"]: r["text"] for r in bukva_rows}
    dups = set()
    for r in letter_rows(slovo_rows):
        if r["attachment_id"] in bukva:
            if bukva[r["attachment_id"]] != r["text"]:
                raise ValueError(f"{r['attachment_id']}: в Slovo {r['text']}, в Bukva {bukva[r['attachment_id']]}")
            dups.add(r["attachment_id"])
    return dups


def new_letter_rows(slovo_rows: list[dict], bukva_rows: list[dict]) -> list[dict]:
    """Видео букв Slovo, которых нет в Bukva."""
    dups = bukva_duplicates(slovo_rows, bukva_rows)
    return [r for r in letter_rows(slovo_rows) if r["attachment_id"] not in dups]


def letters_test_users(slovo_rows: list[dict], bukva_rows: list[dict]) -> list[str]:
    """Люди теста: тест Bukva (train = False, как в Б2/Б3) и люди букв Slovo, которых нет в Bukva."""
    bukva_test = {r["user_id"] for r in bukva_rows if str(r["train"]).strip().lower() != "true"}
    bukva_all = {r["user_id"] for r in bukva_rows}
    slovo_only = {r["user_id"] for r in letter_rows(slovo_rows)} - bukva_all
    return sorted(bukva_test | slovo_only)


def combined_rows(slovo_rows: list[dict], bukva_rows: list[dict], test: set[str]) -> list[dict]:
    """Bukva (все видео) + новые видео букв Slovo. train = человек не из test; source = bukva / slovo."""
    out = []
    for source, rows in (("bukva", bukva_rows), ("slovo", new_letter_rows(slovo_rows, bukva_rows))):
        for r in rows:
            out.append({"attachment_id": r["attachment_id"], "text": r["text"], "user_id": r["user_id"],
                        "train": str(r["user_id"] not in test), "source": source})
    return out


def split_folds(rows: list[dict], users: list[str], folds: int, seed: int = 0) -> list[list[str]]:
    """Делит людей теста на folds частей примерно поровну по числу видео (целые люди)."""
    left = sorted(users)
    parts = []
    for k in range(folds, 1, -1):
        vids = np.array([r["user_id"] for r in rows if r["user_id"] in set(left)])
        mask = split_by_user(vids, 1.0 / k, seed)
        part = sorted(set(vids[mask].tolist()))
        parts.append(part)
        left = [u for u in left if u not in set(part)]
    parts.append(left)
    return parts


def _write(path: Path, rows: list[dict]) -> None:
    with path.open("w", encoding="utf-8", newline="") as f:
        writer = csv.DictWriter(f, fieldnames=COLUMNS, delimiter="\t", extrasaction="ignore")
        writer.writeheader()
        writer.writerows(rows)


def write_split(slovo_rows: list[dict], bukva_rows: list[dict], out: Path, folds: int = 0,
                fold_seed: int = 0) -> dict:
    """Пишет в out:
    test_users.json, combined.tsv           — общая разметка (тест — люди теста);
    bukva_test.tsv, slovo_test.tsv          — два теста отдельно (только люди теста);
    foldK_users.json, foldK.tsv (K = 0..)   — люди части K — тест, остальные люди теста — обучение.
    """
    out.mkdir(parents=True, exist_ok=True)
    users = letters_test_users(slovo_rows, bukva_rows)
    test = set(users)
    rows = combined_rows(slovo_rows, bukva_rows, test)
    (out / "test_users.json").write_text(json.dumps(users, indent=2), encoding="utf-8")
    _write(out / "combined.tsv", rows)
    for source in ("bukva", "slovo"):
        _write(out / f"{source}_test.tsv", [r for r in rows if r["source"] == source and r["user_id"] in test])
    summary = {"test_users": len(users), "videos": len(rows),
               "train": sum(r["train"] == "True" for r in rows),
               "slovo_new": sum(r["source"] == "slovo" for r in rows),
               "slovo_new_train": sum(r["source"] == "slovo" and r["train"] == "True" for r in rows),
               "slovo_duplicates": len(bukva_duplicates(slovo_rows, bukva_rows)), "folds": []}
    if folds > 1:
        for k, part in enumerate(split_folds(rows, users, folds, fold_seed)):
            (out / f"fold{k}_users.json").write_text(json.dumps(part, indent=2), encoding="utf-8")
            fold = set(part)
            _write(out / f"fold{k}.tsv", [{**r, "train": str(r["user_id"] not in fold)} for r in rows])
            summary["folds"].append({"users": len(part), "test": sum(r["user_id"] in fold for r in rows)})
    return summary


def main(argv: Optional[list[str]] = None) -> int:
    for stream in (sys.stdout, sys.stderr):
        if hasattr(stream, "reconfigure"):
            stream.reconfigure(encoding="utf-8", errors="replace")
    parser = argparse.ArgumentParser(description="Буквы Slovo и разметка Bukva + Slovo")
    sub = parser.add_subparsers(dest="cmd", required=True)
    for name in ("ids", "split"):
        p = sub.add_parser(name)
        p.add_argument("--slovo", type=Path, required=True, help="annotations.csv Slovo")
        p.add_argument("--bukva", type=Path, required=True, help="annotations.tsv Bukva")
        p.add_argument("--out", type=Path, required=True)
        if name == "ids":
            p.add_argument("--all", action="store_true", help="все буквы Slovo, вместе с видео из Bukva")
        else:
            p.add_argument("--folds", type=int, default=0, help="разделить людей теста на столько частей")
            p.add_argument("--fold-seed", type=int, default=0)
    args = parser.parse_args(argv)
    slovo, bukva = read_rows(args.slovo), read_rows(args.bukva)
    if args.cmd == "ids":
        rows = letter_rows(slovo) if args.all else new_letter_rows(slovo, bukva)
        args.out.write_text("\n".join(r["attachment_id"] for r in rows) + "\n", encoding="utf-8")
        print(f"{len(rows)} видео -> {args.out}")
        return 0
    summary = write_split(slovo, bukva, args.out, args.folds, args.fold_seed)
    print(json.dumps(summary, ensure_ascii=False))
    return 0


if __name__ == "__main__":
    sys.exit(main())
