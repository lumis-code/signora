"""Тесты аугментаций флага --augment (без TensorFlow). Запуск: python -m pytest ml -q"""

import numpy as np
import pytest

from ml.landmarks.normalize import FEATURE_DIM, FLAGS, LEFT_HAND, POSE, RIGHT_HAND
from ml.train.data import (EXTRA_AUGMENTS, augment, augment_extra, drop_hand_frames, jitter, make_batch,
                           time_warp)
from ml.train.test_data import seq

PARTS = ((LEFT_HAND, 0), (RIGHT_HAND, 1), (POSE, 2))


def hand_like(n=20, seed=0, left=True, right=True):
    """Как seq, но запястье и основание среднего пальца не совпадают (ладонь ненулевая)."""
    x = seq(n, seed, left=left, right=right)
    for sl, on in ((LEFT_HAND, left), (RIGHT_HAND, right)):
        if on:
            x[:, sl.start + 27:sl.start + 29] = x[:, sl.start:sl.start + 2] + 1.0  # точка 9 = запястье + (1, 1)
    return x


def assert_missing_parts_zero(x):
    for sl, k in PARTS:
        missing = x[:, FLAGS.start + k] < 0.5
        assert not x[missing, sl].any()
    assert set(np.unique(x[:, FLAGS])) <= {0.0, 1.0}


def test_time_warp_uses_real_frames_and_changes_speed_within_20_percent():
    x = seq(40)
    y = time_warp(x, np.random.default_rng(1))
    assert y.shape[1] == FEATURE_DIM
    assert 40 / 1.2 - 1 <= len(y) <= 40 / 0.8 + 1
    assert all(any(np.array_equal(row, f) for f in x) for row in y)  # только настоящие кадры
    np.testing.assert_array_equal(y[0], x[0])
    np.testing.assert_array_equal(y[-1], x[-1])
    assert not np.array_equal(np.diff([np.flatnonzero((x == r).all(1))[0] for r in y]),
                              np.ones(len(y) - 1))  # кадры повторяются или пропускаются


def test_time_warp_short_sequence_unchanged():
    x = seq(2)
    np.testing.assert_array_equal(time_warp(x, np.random.default_rng(0)), x)


def test_drop_hand_frames_zeroes_coordinates_with_flags():
    x = seq(200, right=False)
    y = drop_hand_frames(x, np.random.default_rng(0), rate=0.3)
    lost = (x[:, FLAGS.start] == 1) & (y[:, FLAGS.start] == 0)
    assert 20 < lost.sum() < 100
    assert_missing_parts_zero(y)
    kept = ~lost
    np.testing.assert_array_equal(y[kept], x[kept])
    np.testing.assert_array_equal(y[:, POSE], x[:, POSE])  # поза не теряется


def test_drop_hand_frames_never_removes_all_hands():
    x = seq(5)
    np.testing.assert_array_equal(drop_hand_frames(x, np.random.default_rng(0), rate=1.0), x)


def test_jitter_keeps_flags_pose_and_missing_hand():
    x = hand_like(10, right=False)
    y = jitter(x, np.random.default_rng(0), finger_prob=1.0)
    np.testing.assert_array_equal(y[:, FLAGS], x[:, FLAGS])
    np.testing.assert_array_equal(y[:, POSE], x[:, POSE])
    assert not y[:, RIGHT_HAND].any()
    shift = np.abs(y[:, LEFT_HAND] - x[:, LEFT_HAND])
    assert 0 < shift.mean() < 0.2  # шум маленький: в долях ладони (здесь ладонь ~1.4)


def test_augment_extra_is_deterministic_by_seed():
    x = hand_like(30)
    a = augment_extra(x, np.random.default_rng(3))
    b = augment_extra(x, np.random.default_rng(3))
    np.testing.assert_array_equal(a, b)


def test_augment_without_flag_keeps_old_random_stream():
    """--augment берёт случайные числа после базовых: без флага прогоны повторяются как раньше."""
    x = hand_like(30)
    rng = np.random.default_rng(7)
    base = augment(x, rng, pose_dropout=0.3)
    expected = augment_extra(base, rng)
    np.testing.assert_array_equal(augment(x, np.random.default_rng(7), pose_dropout=0.3), base)
    np.testing.assert_array_equal(augment(x, np.random.default_rng(7), pose_dropout=0.3, extra=EXTRA_AUGMENTS), expected)


def test_make_batch_extra_shape_flags_and_determinism():
    seqs = [hand_like(n, s, right=bool(s % 2)) for s, n in enumerate((5, 12, 40, 90))]
    a = make_batch(seqs, 32, np.random.default_rng(0), pose_dropout=0.3, extra=EXTRA_AUGMENTS)
    b = make_batch(seqs, 32, np.random.default_rng(0), pose_dropout=0.3, extra=EXTRA_AUGMENTS)
    assert a.shape == (4, 32, FEATURE_DIM) and a.dtype == np.float32
    np.testing.assert_array_equal(a, b)
    for item in a:
        assert_missing_parts_zero(item)
        assert item[:, FLAGS.start:FLAGS.start + 2].any()  # кисть осталась хоть в одном кадре
    c = make_batch(seqs, 32, np.random.default_rng(1), pose_dropout=0.3, extra=EXTRA_AUGMENTS)
    assert not np.allclose(a, c)


def test_augment_extra_parts_one_by_one():
    x = hand_like(30)
    only_jitter = augment_extra(x, np.random.default_rng(4), parts=("jitter",))
    assert len(only_jitter) == len(x)  # без warp длина та же
    np.testing.assert_array_equal(only_jitter[:, FLAGS], x[:, FLAGS])  # без drop флаги те же
    np.testing.assert_array_equal(augment_extra(x, np.random.default_rng(4), parts=()), x)
    with pytest.raises(ValueError):
        augment_extra(x, np.random.default_rng(4), parts=("blur",))
