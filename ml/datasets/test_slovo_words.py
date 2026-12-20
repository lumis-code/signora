"""Таблица «метка Slovo -> слово -> signId» и деление words_v1. Запуск: python -m pytest ml -q"""

import csv
from pathlib import Path

import numpy as np

from ml.datasets.slovo_words import (EXCLUDED, NO_EVENT, NOT_IN_SLOVO, WORDS_V1_LABEL_MAP, label_map, load_table,
                                     sign_ids, word_ids, words_v1_test_users)
from ml.landmarks.normalize import FEATURE_DIM, FLAGS
from ml.train.data import load_dataset, read_label_map, split_by_user

SIGNS_CSV = Path(__file__).resolve().parents[2] / "content" / "signs.csv"


def signs_words() -> dict[str, str]:
    """{signId: gloss_ru} слов РЖЯ из content/signs.csv."""
    rows = csv.DictReader(SIGNS_CSV.read_text(encoding="utf-8").splitlines())
    return {r["signId"]: r["gloss_ru"] for r in rows if r["language"] == "rsl" and r["category"] == "words"}


def test_thirteen_words_and_no_event():
    m = label_map()
    assert len(m) == 14
    assert m["Привет!"] == "привет"
    assert m["Пока"] == "пока"
    assert m["кто?"] == "кто"
    assert m["я"] == "я"
    assert m[NO_EVENT] == NO_EVENT
    assert len(sign_ids()) == 13


def test_sign_ids_match_content_signs():
    """signId есть в content/signs.csv, и наше слово = его gloss_ru (по нему распознаватель ищет модель)."""
    words = signs_words()
    for word, sign_id in sign_ids().items():
        assert words[sign_id] == word, sign_id


def test_other_gestures_excluded():
    m = label_map()
    for label in EXCLUDED:
        assert label not in m, label
    assert "Я" not in m  # буква, а не «я»
    assert "пока (что)" not in m and "еще нет" not in m


def test_words_without_slovo_stay_without_ai():
    m = label_map()
    for word in NOT_IN_SLOVO:
        assert word not in m.values()
    # остальные слова главы 2 из signs.csv все есть в таблице
    assert set(signs_words().values()) - set(m.values()) == set(NOT_IN_SLOVO)


def test_table_columns_and_label_map_for_train(tmp_path):
    rows = load_table()
    assert set(rows[0]) == {"word", "slovo_label", "sign_id", "note"}
    from ml.datasets.slovo_words import TABLE
    assert read_label_map(TABLE) == label_map()


def test_word_ids_keep_only_mapped_labels():
    rows = [{"attachment_id": "a", "text": "Привет!"}, {"attachment_id": "b", "text": "пока (что)"},
            {"attachment_id": "c", "text": "Я"}, {"attachment_id": "d", "text": "no_event"},
            {"attachment_id": "e", "text": "еще нет"}]
    assert word_ids(rows) == ["a", "d"]
    assert word_ids(rows, WORDS_V1_LABEL_MAP) == ["a", "d", "e"]


def _seq(hands=True):
    x = np.ones((5, FEATURE_DIM), dtype=np.float32)
    x[:, FLAGS.start:FLAGS.start + 2] = 1.0 if hands else 0.0
    return x


def test_load_dataset_with_label_map(tmp_path):
    for name in ("v1", "v2", "v3"):
        np.save(tmp_path / f"{name}.npy", _seq())
    ann = tmp_path / "annotations.csv"
    ann.write_text("attachment_id\ttext\tuser_id\ttrain\n"
                   "v1\tкто?\tu1\tTrue\nv2\tпока (что)\tu1\tTrue\nv3\tno_event\tu2\tFalse\n", encoding="utf-8")
    d = load_dataset(tmp_path, ann, label_map=label_map())
    assert d.classes == ["кто", NO_EVENT]
    assert d.ids == ["v1", "v3"]


def test_words_v1_test_users_repeats_split(tmp_path):
    slovo, bukva, files, users = [], [], {}, []
    for i in range(40):
        vid, user = f"s{i}", f"u{i % 8}"
        slovo.append({"attachment_id": vid, "text": "да" if i % 2 else "благодарность", "user_id": user})
        np.save(tmp_path / f"{vid}.npy", _seq())
        files[vid] = tmp_path / f"{vid}.npy"
        users.append(user)
    # видео без рук и не из карты в деление не идут
    slovo.append({"attachment_id": "x", "text": "да", "user_id": "u_no_hands"})
    np.save(tmp_path / "x.npy", _seq(hands=False))
    files["x"] = tmp_path / "x.npy"
    slovo.append({"attachment_id": "y", "text": "Я", "user_id": "u_letter"})
    # пустой ролик Bukva без рук идёт
    bukva.append({"attachment_id": "b0", "text": NO_EVENT, "user_id": "ub"})
    np.save(tmp_path / "b0.npy", _seq(hands=False))
    files["b0"] = tmp_path / "b0.npy"
    users.append("ub")

    got = words_v1_test_users(slovo, bukva, files)
    users = np.array(users)
    expected = sorted(set(users[split_by_user(users, 0.25, seed=12345)].tolist()))
    assert got == expected
    assert "u_no_hands" not in got and "u_letter" not in got


def test_pretrain_rows_merge_all_into_train():
    from ml.datasets.slovo_words import pretrain_rows

    bukva = [{"attachment_id": "b1", "text": "А", "user_id": "u1", "train": "False"}]
    slovo = [{"attachment_id": "s1", "text": "А", "user_id": "u2", "train": "False"},
             {"attachment_id": "b1", "text": "А", "user_id": "u1", "train": "True"}]
    rows = pretrain_rows(bukva, slovo)
    assert [r["attachment_id"] for r in rows] == ["b1", "s1"]
    assert {r["train"] for r in rows} == {"True"}


def test_sign_ids_go_to_labels_json():
    from ml.datasets.slovo_words import TABLE
    from ml.train.train import sign_ids_extra

    extra = sign_ids_extra(TABLE, ["кто", "привет", NO_EVENT])
    assert extra == {"sign_ids": {"кто": "q_kto", "привет": "greet_privet"}}
    assert sign_ids_extra(None, ["кто"]) == {}
