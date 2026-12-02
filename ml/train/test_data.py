"""Тесты данных и метрик (без TensorFlow). Запуск: python -m pytest ml -q"""

import numpy as np
import pytest

from ml.landmarks.normalize import FEATURE_DIM, FLAGS, LEFT_HAND, POSE, RIGHT_HAND
from ml.train.data import (
    NO_EVENT,
    affine,
    label_order,
    load_dataset,
    make_batch,
    mirror,
    resample_nearest,
    split_by_user,
)
from ml.train.metrics import pick_threshold, verification_table


def seq(n=10, seed=0, left=True, right=True, pose=True):
    rng = np.random.default_rng(seed)
    x = rng.normal(size=(n, FEATURE_DIM)).astype(np.float32)
    for sl, on, k in ((LEFT_HAND, left, 0), (RIGHT_HAND, right, 1), (POSE, pose, 2)):
        if not on:
            x[:, sl] = 0
        x[:, FLAGS.start + k] = 1.0 if on else 0.0
    return x


def test_label_order():
    assert label_order(["Б", NO_EVENT, "А", "Ё", "Е"]) == ["А", "Б", "Е", "Ё", NO_EVENT]


def test_resample_nearest_keeps_real_frames():
    x = seq(7)
    y = resample_nearest(x, 32)
    assert y.shape == (32, FEATURE_DIM)
    assert all(any(np.array_equal(row, f) for f in x) for row in y)  # только настоящие кадры
    np.testing.assert_array_equal(y[0], x[0])
    np.testing.assert_array_equal(y[-1], x[-1])
    assert resample_nearest(x[:0], 8).shape == (8, FEATURE_DIM)


def test_mirror_twice_is_identity_and_swaps_hands():
    x = seq(5, left=True, right=False)
    m = mirror(x)
    assert m[:, FLAGS.start].tolist() == [0.0] * 5 and m[:, FLAGS.start + 1].tolist() == [1.0] * 5
    np.testing.assert_allclose(m[:, RIGHT_HAND][:, 0::3], -x[:, LEFT_HAND][:, 0::3])  # x меняет знак
    np.testing.assert_allclose(m[:, RIGHT_HAND][:, 1::3], x[:, LEFT_HAND][:, 1::3])   # y тот же
    np.testing.assert_allclose(mirror(m), x)


def test_mirror_swaps_shoulders():
    x = seq(1)
    pose = x[0, POSE].reshape(25, 3)
    m = mirror(x)[0, POSE].reshape(25, 3)
    np.testing.assert_allclose(m[11], [-pose[12, 0], pose[12, 1], pose[12, 2]])
    np.testing.assert_allclose(m[0], [-pose[0, 0], pose[0, 1], pose[0, 2]])  # нос остаётся носом


def test_affine_keeps_missing_parts_zero():
    x = seq(4, right=False)
    y = affine(x, scale=1.1, angle=0.2, shift=np.array([0.1, -0.1]))
    assert not y[:, RIGHT_HAND].any()
    np.testing.assert_array_equal(y[:, FLAGS], x[:, FLAGS])
    assert not np.allclose(y[:, LEFT_HAND], x[:, LEFT_HAND])


def test_make_batch_with_and_without_augmentation():
    seqs = [seq(5, 1), seq(40, 2)]
    plain = make_batch(seqs, 16)
    assert plain.shape == (2, 16, FEATURE_DIM)
    np.testing.assert_array_equal(plain, make_batch(seqs, 16))  # без rng детерминированно
    aug = make_batch(seqs, 16, np.random.default_rng(0))
    assert aug.shape == plain.shape and not np.allclose(aug, plain)


def test_split_by_user_keeps_people_whole():
    users = np.array(["a"] * 5 + ["b"] * 5 + ["c"] * 5 + ["d"] * 5)
    val = split_by_user(users, 0.25, seed=1)
    for u in np.unique(users):
        assert len(set(val[users == u])) == 1
    assert 0 < val.sum() < len(users)


def test_load_dataset(tmp_path):
    (tmp_path / "npy").mkdir()
    np.save(tmp_path / "npy" / "v1.npy", seq(10))
    np.save(tmp_path / "npy" / "v2.npy", seq(10, left=False, right=False))  # рук нет: буква пропускается
    np.save(tmp_path / "npy" / "v3.npy", seq(10, left=False, right=False))  # no_event без рук остаётся
    ann = tmp_path / "annotations.tsv"
    ann.write_text(
        "attachment_id\tuser_id\ttext\ttrain\n"
        "v1\tu1\tБ\tTrue\nv2\tu1\tА\tTrue\nv3\tu2\tno_event\tFalse\nv4\tu2\tА\tFalse\n",
        encoding="utf-8",
    )
    d = load_dataset(tmp_path / "npy", ann)
    assert d.classes == ["А", "Б", NO_EVENT]
    assert d.ids == ["v1", "v3"]
    assert d.labels.tolist() == [1, 2]
    assert d.is_train.tolist() == [True, False]
    assert d.skipped == {"нет .npy": 1, "пустое": 0, "нет рук ни в одном кадре": 1}


def test_without_pose_matches_normalizer_without_pose():
    """without_pose из признаков с плечами == normalize_sequence, когда позы нет вовсе."""
    from ml.landmarks.normalize import normalize_sequence
    from ml.train.data import without_pose

    rng = np.random.default_rng(3)
    n, aspect = 6, 0.75
    lefts = [rng.uniform(0.3, 0.7, size=(21, 3)) if t % 3 else None for t in range(n)]
    rights = [rng.uniform(0.3, 0.7, size=(21, 3)) for _ in range(n)]
    poses = []
    for _ in range(n):
        p = rng.uniform(0.3, 0.7, size=(33, 3))
        p[11, :2], p[12, :2] = [0.6, 0.4], [0.4, 0.4]
        poses.append(p)
    with_body = normalize_sequence(lefts, rights, poses, aspect)
    expected = normalize_sequence(lefts, rights, [None] * n, aspect)
    np.testing.assert_allclose(without_pose(with_body), expected, atol=1e-5)


def test_make_batch_pose_dropout_removes_pose():
    seqs = [seq(10, s) for s in range(4)]
    batch = make_batch(seqs, 8, np.random.default_rng(0), pose_dropout=1.0)
    assert not batch[:, :, POSE].any()
    assert not batch[:, :, FLAGS.start + 2].any()


def test_verification_table():
    # 2 буквы + no_event. Показ 0 уверенно буква 0, показ 1 - no_event.
    probs = np.array([[0.9, 0.05, 0.05], [0.1, 0.2, 0.7]])
    labels = np.array([0, 2])
    table = verification_table(probs, labels, target_classes=[0, 1], thresholds=(0.1, 0.5),
                               classes=["А", "Б", NO_EVENT])
    # Пары (показали -> цель): 0->1 (0.05, нет), 2->0 (0.1, да), 2->1 (0.2, да)
    assert table[0]["accept"] == 1.0
    assert table[0]["false_accept"] == pytest.approx(2 / 3)
    assert table[0]["worst_pair"] == 1.0 and table[0]["pairs_over_30"] == 2
    assert table[0]["worst_pair_name"] == f"{NO_EVENT} -> Б"
    assert table[1]["false_accept"] == 0.0 and table[1]["worst_pair"] == 0.0
    assert pick_threshold(table, max_false_accept=0.0)["threshold"] == 0.5
    assert pick_threshold(table, max_false_accept=1.0, max_pair_false_accept=1.0)["threshold"] == 0.1


def test_load_dataset_merges_several_annotations(tmp_path):
    """Второй датасет: только классы первого, без повторов видео, человек целиком в train или в test."""
    (tmp_path / "npy" / "a").mkdir(parents=True)
    (tmp_path / "npy" / "b").mkdir()
    for name in ("a/v1", "a/v2", "b/v3", "b/v4", "b/v5"):
        np.save(tmp_path / "npy" / f"{name}.npy", seq(10))
    first = tmp_path / "bukva.tsv"
    first.write_text("attachment_id\tuser_id\ttext\ttrain\n"
                     "v1\tu1\tА\tTrue\nv2\tu2\tБ\tFalse\n", encoding="utf-8")
    second = tmp_path / "slovo.csv"
    second.write_text("attachment_id\ttext\tuser_id\ttrain\n"
                      "v1\tА\tu1\tTrue\n"        # то же видео, что в первом: пропускаем
                      "v3\tА\tu2\tTrue\n"        # u2 в первом датасете в test: тоже в test
                      "v4\tкошка\tu3\tTrue\n"    # класса нет в первом датасете: пропускаем
                      "v5\tБ\tu3\tFalse\n", encoding="utf-8")
    d = load_dataset(tmp_path / "npy", [first, second])
    assert d.classes == ["А", "Б"]
    assert d.ids == ["v1", "v2", "v3", "v5"]
    assert d.is_train.tolist() == [True, False, False, False]
    assert d.source.tolist() == [0, 0, 1, 1]


def test_load_dataset_label_map_renames_and_filters(tmp_path):
    """Карта слов: берём только нужные жесты Slovo и называем их нашими словами."""
    (tmp_path / "npy").mkdir()
    for name in ("v1", "v2", "v3"):
        np.save(tmp_path / "npy" / f"{name}.npy", seq(10))
    ann = tmp_path / "slovo.csv"
    ann.write_text("attachment_id\ttext\tuser_id\ttrain\n"
                   "v1\tблагодарность\tu1\tTrue\nv2\tПривет!\tu1\tTrue\nv3\tкошка\tu2\tFalse\n", encoding="utf-8")
    words = tmp_path / "words.csv"
    words.write_text("word,slovo_label,status,note\nспасибо,благодарность,замена,\nпривет,Привет!,slovo,\n",
                     encoding="utf-8")
    d = load_dataset(tmp_path / "npy", ann, label_map=words)
    assert d.classes == ["привет", "спасибо"]
    assert d.ids == ["v1", "v2"]
    assert [d.classes[i] for i in d.labels] == ["спасибо", "привет"]
