"""Буквы Slovo и разметка Bukva + Slovo (Б9). Запуск: python -m pytest ml -q"""

import csv
import json

import pytest

from ml.datasets.slovo_letters import (bukva_duplicates, combined_rows, is_letter, letter_rows, new_letter_rows,
                                       split_folds, letters_test_users, write_split)
from ml.datasets.slovo_words import label_map
from ml.train.data import RSL_ALPHABET


def test_letters_are_capital_33_and_lowercase_ya_is_word():
    assert len(RSL_ALPHABET) == 33
    assert all(is_letter(c) for c in RSL_ALPHABET)
    assert is_letter("Ё") and is_letter("Я")
    assert not is_letter("я")          # местоимение «я», слово главы 2
    assert not is_letter("ё")
    assert not is_letter("no_event")
    assert not is_letter("ЯЯ") and not is_letter("")
    # «я» в таблице слов, «Я» — нет: модели букв и слов не делят классы
    assert label_map()["я"] == "я" and "Я" not in label_map()


def _slovo():
    return [
        {"attachment_id": "dup", "text": "А", "user_id": "bt", "train": "True"},
        {"attachment_id": "s1", "text": "Щ", "user_id": "bt", "train": "False"},
        {"attachment_id": "s2", "text": "Ё", "user_id": "tr", "train": "True"},
        {"attachment_id": "s3", "text": "Б", "user_id": "new", "train": "True"},
        {"attachment_id": "w1", "text": "я", "user_id": "tr", "train": "True"},
        {"attachment_id": "w2", "text": "Привет!", "user_id": "bt", "train": "True"},
    ]


def _bukva():
    return [
        {"attachment_id": "dup", "text": "А", "user_id": "bt", "train": "False"},
        {"attachment_id": "b1", "text": "Щ", "user_id": "tr", "train": "True"},
        {"attachment_id": "b2", "text": "no_event", "user_id": "tr", "train": "True"},
        {"attachment_id": "b3", "text": "Ш", "user_id": "bt2", "train": "False"},
    ]


def test_letter_rows_skip_words():
    assert [r["attachment_id"] for r in letter_rows(_slovo())] == ["dup", "s1", "s2", "s3"]


def test_duplicates_of_bukva_are_dropped():
    assert bukva_duplicates(_slovo(), _bukva()) == {"dup"}
    assert [r["attachment_id"] for r in new_letter_rows(_slovo(), _bukva())] == ["s1", "s2", "s3"]


def test_duplicate_with_other_label_is_error():
    bukva = _bukva()
    bukva[0] = {**bukva[0], "text": "Б"}
    with pytest.raises(ValueError):
        bukva_duplicates(_slovo(), bukva)


def test_test_users_are_bukva_test_and_people_only_in_slovo():
    # bt, bt2 — тест Bukva; new — есть только в буквах Slovo; tr — обучение Bukva
    assert letters_test_users(_slovo(), _bukva()) == ["bt", "bt2", "new"]


def test_combined_rows_split_by_people_not_slovo_train_column():
    test = set(letters_test_users(_slovo(), _bukva()))
    rows = {r["attachment_id"]: r for r in combined_rows(_slovo(), _bukva(), test)}
    assert set(rows) == {"dup", "b1", "b2", "b3", "s1", "s2", "s3"}   # дубль один раз, слов нет
    assert rows["dup"]["source"] == "bukva" and rows["s1"]["source"] == "slovo"
    assert rows["s1"]["train"] == "False"      # человек теста Bukva, хотя в Slovo train=False/True неважно
    assert rows["s3"]["train"] == "False"      # человек только из Slovo — тест
    assert rows["s2"]["train"] == "True"       # человек из обучения Bukva
    assert rows["b3"]["train"] == "False" and rows["b1"]["train"] == "True"
    # ни один человек теста не попал в обучение
    assert not {r["user_id"] for r in rows.values() if r["train"] == "True"} & test


def test_split_folds_cover_test_people_once():
    rows = [{"user_id": f"u{i % 7}"} for i in range(70)]
    users = [f"u{i}" for i in range(7)]
    parts = split_folds(rows, users, 2, seed=0)
    assert len(parts) == 2 and all(parts)
    assert sorted(parts[0] + parts[1]) == users
    assert not set(parts[0]) & set(parts[1])


def test_write_split_files(tmp_path):
    summary = write_split(_slovo(), _bukva(), tmp_path, folds=2)
    assert summary["slovo_duplicates"] == 1 and summary["slovo_new"] == 3 and summary["slovo_new_train"] == 1
    assert json.loads((tmp_path / "test_users.json").read_text(encoding="utf-8")) == ["bt", "bt2", "new"]

    def read(name):
        return list(csv.DictReader((tmp_path / name).read_text(encoding="utf-8").splitlines(), delimiter="\t"))

    assert {r["attachment_id"] for r in read("bukva_test.tsv")} == {"dup", "b3"}
    assert {r["attachment_id"] for r in read("slovo_test.tsv")} == {"s1", "s3"}
    folds = [json.loads((tmp_path / f"fold{k}_users.json").read_text(encoding="utf-8")) for k in range(2)]
    assert sorted(folds[0] + folds[1]) == ["bt", "bt2", "new"]
    for k in range(2):
        rows = read(f"fold{k}.tsv")
        test = {r["user_id"] for r in rows if r["train"] == "False"}
        assert test == set(folds[k])
        # обучение Bukva всегда в обучении
        assert all(r["train"] == "True" for r in rows if r["user_id"] == "tr")
