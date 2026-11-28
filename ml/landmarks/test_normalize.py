"""Тесты нормализации. Запуск из корня репозитория: python -m pytest ml/landmarks -q"""

import numpy as np
import pytest

from ml.landmarks.normalize import (
    FEATURE_DIM,
    FLAGS,
    LEFT_HAND,
    POSE,
    POSE_LEFT_SHOULDER,
    POSE_RIGHT_SHOULDER,
    RIGHT_HAND,
    normalize_sequence,
)


def make_pose(left_shoulder=(0.6, 0.5), right_shoulder=(0.4, 0.5)):
    rng = np.random.default_rng(0)
    pose = rng.uniform(0.3, 0.7, size=(33, 3))
    pose[POSE_LEFT_SHOULDER] = [*left_shoulder, 0.0]
    pose[POSE_RIGHT_SHOULDER] = [*right_shoulder, 0.0]
    return pose


def make_hand(wrist=(0.5, 0.7), seed=1):
    rng = np.random.default_rng(seed)
    hand = rng.uniform(-0.05, 0.05, size=(21, 3)) + [*wrist, 0.0]
    hand[0] = [*wrist, 0.0]
    hand[9] = [wrist[0], wrist[1] - 0.1, 0.0]
    return hand


def test_shape_dtype_and_missing_parts():
    out = normalize_sequence([None, make_hand()], [None, None], [make_pose(), None], aspect=1.0)
    assert out.shape == (2, FEATURE_DIM)
    assert out.dtype == np.float32
    # кадр 0: только поза
    assert out[0, FLAGS].tolist() == [0.0, 0.0, 1.0]
    assert not out[0, LEFT_HAND].any() and not out[0, RIGHT_HAND].any()
    # кадр 1: только левая кисть, поза пустая
    assert out[1, FLAGS].tolist() == [1.0, 0.0, 0.0]
    assert not out[1, POSE].any()


def test_shoulders_map_to_plus_minus_half():
    out = normalize_sequence([None], [None], [make_pose()], aspect=1.0)
    pose = out[0, POSE].reshape(25, 3)
    assert pose[POSE_LEFT_SHOULDER, :2] == pytest.approx([0.5, 0.0], abs=1e-6)
    assert pose[POSE_RIGHT_SHOULDER, :2] == pytest.approx([-0.5, 0.0], abs=1e-6)


def test_invariant_to_shift_and_zoom():
    pose, hand = make_pose(), make_hand()
    a = normalize_sequence([hand], [None], [pose], aspect=1.0)

    shift, zoom = np.array([0.1, -0.05, 0.0]), 0.5
    pose2 = pose * zoom + shift
    hand2 = hand * zoom + shift
    hand2[:, 2] = hand[:, 2] * zoom  # z кисти считается от запястья, сдвиг его не меняет
    pose2[:, 2] = pose[:, 2] * zoom
    b = normalize_sequence([hand2], [None], [pose2], aspect=1.0)
    np.testing.assert_allclose(a, b, atol=1e-5)


def test_aspect_ratio_is_applied():
    # Плечи на 0.1 ширины друг от друга в кадре 16:9 и 0.1 * 16/9 высоты по вертикали:
    # в одинаковых единицах это одно и то же расстояние.
    aspect = 16 / 9
    pose_h = make_pose(left_shoulder=(0.55, 0.5), right_shoulder=(0.45, 0.5))
    pose_v = make_pose(left_shoulder=(0.5, 0.5 + 0.05 * aspect), right_shoulder=(0.5, 0.5 - 0.05 * aspect))
    hand = make_hand(wrist=(0.5, 0.5))
    hand[:, :2] = [0.6, 0.5]  # кисть на 0.1 ширины правее центра
    h = normalize_sequence([hand], [None], [pose_h], aspect=aspect)
    v = normalize_sequence([hand], [None], [pose_v], aspect=aspect)
    # В обоих случаях ширина плеч одинакова, значит x кисти тоже
    assert h[0, LEFT_HAND][0] == pytest.approx(v[0, LEFT_HAND][0], abs=1e-5)
    assert h[0, LEFT_HAND][0] == pytest.approx(1.0, abs=1e-5)


def test_frame_without_pose_uses_nearest_body_frame():
    pose, hand = make_pose(), make_hand()
    with_pose = normalize_sequence([hand], [None], [pose], aspect=1.0)
    seq = normalize_sequence([hand, hand, hand], [None, None, None], [None, pose, None], aspect=1.0)
    for t in range(3):
        np.testing.assert_allclose(seq[t, LEFT_HAND], with_pose[0, LEFT_HAND], atol=1e-6)


def test_fallback_to_wrist_when_no_pose_at_all():
    out = normalize_sequence([None], [make_hand()], [None], aspect=1.0)
    hand = out[0, RIGHT_HAND].reshape(21, 3)
    assert hand[0, :2] == pytest.approx([0.0, 0.0], abs=1e-6)
    assert np.linalg.norm(hand[9, :2]) == pytest.approx(1.0, abs=1e-6)
    assert out[0, FLAGS].tolist() == [0.0, 1.0, 0.0]


def test_empty_sequence():
    out = normalize_sequence([], [], [], aspect=1.0)
    assert out.shape == (0, FEATURE_DIM)


def test_length_mismatch_raises():
    with pytest.raises(ValueError):
        normalize_sequence([None], [], [None], aspect=1.0)
