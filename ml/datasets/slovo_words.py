"""Слова главы 2 в датасете Slovo: таблица «метка Slovo -> наше слово -> signId» и списки видео.

Таблица в slovo_words.csv рядом (колонки word, slovo_label, sign_id, note). word — как gloss_ru
в content/signs.csv и класс в labels.json (так распознаватель находит модель для жеста),
sign_id — signId урока. Карту можно передать в train.py как --label-map.

В Slovo 13 из 15 слов главы 2. «нет» и «спасибо» в Slovo нет, они остаются тренировкой без ИИ.
Похожие по названию метки Slovo — другие жесты, их брать нельзя (EXCLUDED).

    # attachment_id видео 13 слов + no_event (для extract.py --ids)
    python -m ml.datasets.slovo_words ids --annotations ml/data/raw/slovo/annotations.csv --out ids.txt
    # люди, которых не видела words_v1 (её тест), см. words_v1_test_users
    python -m ml.datasets.slovo_words words-v1-test-users --slovo ml/data/raw/slovo/annotations.csv \
        --bukva ml/data/raw/bukva/annotations.tsv --landmarks ml/data/landmarks --out test_users.json
    # Bukva + Slovo в одну разметку для предобучения (без людей теста слов)
    python -m ml.datasets.slovo_words pretrain-annotations ml/data/raw/bukva/annotations.tsv \
        ml/data/raw/slovo/annotations.csv --exclude-users test_users.json --out pretrain.tsv
"""

from __future__ import annotations

import argparse
import csv
import json
import sys
from pathlib import Path
from typing import Optional

import numpy as np

from ml.landmarks.normalize import FEATURE_DIM, FLAGS

TABLE = Path(__file__).with_name("slovo_words.csv")
NO_EVENT = "no_event"

# Метки Slovo, похожие на наши слова, но это другие жесты.
EXCLUDED = {
    "пока (что)": "наречие «пока что», не прощание",
    "еще нет": "не «нет»",
    "Я": "буква дактиля, не местоимение «я»",
    "благодарность": "не «спасибо»; words_v1 временно училась на ней",
}
# Слова главы 2, которых в Slovo нет.
NOT_IN_SLOVO = ("нет", "спасибо")

# Как училась words_v1 (Алихан, ml/datasets/words_ch2.csv в ветке ml/alphabet-v3, 2026-12-03):
# 15 слов, «нет» и «спасибо» на заменах, no_event из Slovo и Bukva, тест — 25% людей, зерно 12345.
WORDS_V1_LABEL_MAP = {
    "Привет!": "привет", "Пока": "пока", "хорошо": "хорошо", "да": "да", "еще нет": "нет",
    "благодарность": "спасибо", "я": "я", "ты": "ты", "имя": "имя", "что": "что", "кто?": "кто",
    "почему": "почему", "друг": "друг", "рад": "рад", "знать": "знать", NO_EVENT: NO_EVENT,
}
WORDS_V1_TEST_FRACTION = 0.25
WORDS_V1_TEST_SEED = 12345


def load_table(path: Path = TABLE) -> list[dict]:
    return list(csv.DictReader(Path(path).read_text(encoding="utf-8").splitlines()))


def label_map(path: Path = TABLE) -> dict[str, str]:
    """{метка Slovo: наше слово}."""
    return {r["slovo_label"]: r["word"] for r in load_table(path)}


def sign_ids(path: Path = TABLE) -> dict[str, str]:
    """{наше слово: signId}, без no_event."""
    return {r["word"]: r["sign_id"] for r in load_table(path) if r["sign_id"]}


def read_rows(path: Path) -> list[dict]:
    text = Path(path).read_text(encoding="utf-8")
    delimiter = "\t" if "\t" in text.splitlines()[0] else ","
    return list(csv.DictReader(text.splitlines(), delimiter=delimiter))


def word_ids(rows: list[dict], mapping: Optional[dict[str, str]] = None) -> list[str]:
    """attachment_id видео, чья метка есть в карте (по умолчанию 13 слов + no_event)."""
    mapping = label_map() if mapping is None else mapping
    return [r["attachment_id"] for r in rows if r["text"] in mapping]


def _usable(npy: Optional[Path], label: str) -> bool:
    """Те же правила пропуска, что в ml.train.data.load_dataset."""
    if npy is None:
        return False
    x = np.load(npy)
    if x.ndim != 2 or x.shape[1] != FEATURE_DIM or len(x) == 0:
        return False
    return label == NO_EVENT or bool(x[:, FLAGS.start:FLAGS.start + 2].any())


def words_v1_test_users(slovo_rows: list[dict], bukva_rows: list[dict], npy_files: dict[str, Path]) -> list[str]:
    """Люди теста words_v1: повтор её деления (train.py --test-fraction 0.25, зерно 12345).

    Данные words_v1: видео Slovo с метками WORDS_V1_LABEL_MAP и пустые ролики Bukva, для которых
    есть точки и в которых есть руки (кроме no_event); тест — люди по порядку перемешивания,
    пока не наберётся 25% видео. Если наборы точек немного отличаются, может сдвинуться только
    последний человек, поэтому результат проверяем по точности words_v1 (на тесте заметно ниже).
    """
    from ml.train.data import split_by_user

    users, seen = [], set()
    for rows in (slovo_rows, bukva_rows):
        for r in rows:
            label = WORDS_V1_LABEL_MAP.get(r["text"])
            if label is None or r["attachment_id"] in seen:
                continue
            seen.add(r["attachment_id"])
            if _usable(npy_files.get(r["attachment_id"]), label):
                users.append(r.get("user_id", ""))
    users = np.array(users)
    mask = split_by_user(users, WORDS_V1_TEST_FRACTION, seed=WORDS_V1_TEST_SEED)
    return sorted(set(users[mask].tolist()))


def pretrain_rows(*datasets: list[dict]) -> list[dict]:
    """Разметки нескольких датасетов в одну для предобучения: все видео в обучение (train=True),
    одинаковые метки (буквы Bukva и Slovo, no_event) — один класс. Повтор attachment_id пропускается."""
    out, seen = [], set()
    for rows in datasets:
        for r in rows:
            if r["attachment_id"] in seen:
                continue
            seen.add(r["attachment_id"])
            out.append({"attachment_id": r["attachment_id"], "text": r["text"],
                        "user_id": r.get("user_id", ""), "train": "True"})
    return out


def without_users(rows: list[dict], users) -> list[dict]:
    """Строки разметки без видео этих людей (например, теста слов: их не должна видеть и модель предобучения)."""
    users = set(users)
    return [r for r in rows if r.get("user_id", "") not in users]


def check_no_users(rows: list[dict], users) -> None:
    """ValueError, если в разметке есть видео кого-то из users (защита от утечки теста в обучение)."""
    leaked = sorted({r.get("user_id", "") for r in rows} & set(users))
    if leaked:
        raise ValueError(f"в разметке есть люди теста ({len(leaked)}): {', '.join(leaked[:5])}")


def main(argv: Optional[list[str]] = None) -> int:
    for stream in (sys.stdout, sys.stderr):
        if hasattr(stream, "reconfigure"):
            stream.reconfigure(encoding="utf-8", errors="replace")
    parser = argparse.ArgumentParser(description="Слова главы 2 в Slovo")
    sub = parser.add_subparsers(dest="cmd", required=True)
    p_ids = sub.add_parser("ids", help="attachment_id видео 13 слов + no_event (для extract.py --ids)")
    p_ids.add_argument("--annotations", type=Path, required=True)
    p_ids.add_argument("--out", type=Path, required=True)
    p_ids.add_argument("--words-v1", action="store_true", help="метки words_v1 (с заменами «нет», «спасибо»)")
    p_test = sub.add_parser("words-v1-test-users", help="люди теста words_v1 -> JSON")
    p_test.add_argument("--slovo", type=Path, required=True)
    p_test.add_argument("--bukva", type=Path, required=True)
    p_test.add_argument("--landmarks", type=Path, required=True, help="папка, где ищутся .npy Slovo и Bukva")
    p_test.add_argument("--out", type=Path, required=True)
    p_pre = sub.add_parser("pretrain-annotations", help="Bukva + Slovo в одну разметку для предобучения")
    p_pre.add_argument("annotations", type=Path, nargs="+")
    p_pre.add_argument("--exclude-users", type=Path, default=None,
                       help="JSON со списком user_id: их видео не брать (люди теста слов)")
    p_pre.add_argument("--out", type=Path, required=True)
    args = parser.parse_args(argv)

    if args.cmd == "ids":
        ids = word_ids(read_rows(args.annotations), WORDS_V1_LABEL_MAP if args.words_v1 else None)
        args.out.write_text("\n".join(ids) + "\n", encoding="utf-8")
        print(f"{len(ids)} видео -> {args.out}")
        return 0
    if args.cmd == "pretrain-annotations":
        rows = pretrain_rows(*(read_rows(a) for a in args.annotations))
        if args.exclude_users:
            test_users = json.loads(args.exclude_users.read_text(encoding="utf-8"))
            before = len(rows)
            rows = without_users(rows, test_users)
            check_no_users(rows, test_users)
            print(f"Без {len(test_users)} человек из {args.exclude_users}: убрано {before - len(rows)} видео")
        with args.out.open("w", encoding="utf-8", newline="") as f:
            writer = csv.DictWriter(f, fieldnames=["attachment_id", "text", "user_id", "train"], delimiter="\t")
            writer.writeheader()
            writer.writerows(rows)
        print(f"{len(rows)} видео, {len({r['text'] for r in rows})} классов -> {args.out}")
        return 0
    files = {p.stem: p for p in args.landmarks.rglob("*.npy")}
    users = words_v1_test_users(read_rows(args.slovo), read_rows(args.bukva), files)
    args.out.write_text(json.dumps(users, indent=2), encoding="utf-8")
    print(f"{len(users)} человек -> {args.out}")
    return 0


if __name__ == "__main__":
    sys.exit(main())
