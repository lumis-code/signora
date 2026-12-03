"""Модель собирается, обучается шаг, конвертируется в TFLite и даёт те же ответы.

Нужен TensorFlow, без него тесты пропускаются.
"""

from pathlib import Path

import numpy as np
import pytest

tf = pytest.importorskip("tensorflow")

from ml.landmarks.normalize import FEATURE_DIM  # noqa: E402
from ml.landmarks.normalize import FLAGS, LEFT_HAND, RIGHT_HAND  # noqa: E402
from ml.train.model import HAND_MOTION_DIM, HAND_SHAPE_DIM, AddVelocity, HandMotion, HandShape, build_model  # noqa: E402
from ml.train.train import check_tflite, export_tflite  # noqa: E402


def test_velocity_layer():
    x = np.arange(2 * 3 * 2, dtype=np.float32).reshape(2, 3, 2)
    y = np.asarray(AddVelocity()(x))
    assert y.shape == (2, 3, 4)
    np.testing.assert_allclose(y[:, 0, 2:], 0)                    # в первом кадре скорость 0
    np.testing.assert_allclose(y[:, 1:, 2:], x[:, 1:] - x[:, :-1])


def _frames_with_hands(n=4, seed=0):
    rng = np.random.default_rng(seed)
    x = np.zeros((1, n, FEATURE_DIM), dtype=np.float32)
    x[0, :, LEFT_HAND] = rng.normal(size=(n, 63))
    x[0, :, FLAGS.start] = 1.0  # левая есть, правой нет
    return x


def test_hand_shape_invariant_to_shift_and_scale_and_zero_without_hand():
    x = _frames_with_hands()
    y = np.asarray(HandShape()(x))
    assert y.shape == (1, 4, 2 * HAND_SHAPE_DIM)
    assert np.allclose(y[..., HAND_SHAPE_DIM:], 0)            # правой кисти нет
    assert np.abs(y[..., :15]).max() <= 1 + 1e-5              # косинусы
    moved = x.copy()
    pts = moved[0, :, LEFT_HAND].reshape(4, 21, 3) * 2.5 + np.array([0.3, -0.7, 0.1])
    moved[0, :, LEFT_HAND] = pts.reshape(4, 63)
    np.testing.assert_allclose(np.asarray(HandShape()(moved)), y, atol=1e-4)


def test_hand_motion_sees_slow_movement_and_ignores_missing_hand():
    n = 12
    x = np.zeros((1, n, FEATURE_DIM), dtype=np.float32)
    x[0, :, FLAGS.start + 1] = 1.0                     # правая кисть есть, левой нет
    y_wrist = RIGHT_HAND.start + 1                     # y запястья
    x[0, :, y_wrist] = np.linspace(0, 1.1, n)          # медленно вниз: 0.1 за кадр
    x[0, 0, FLAGS.start + 1] = 0.0                     # в первом кадре кисти нет
    y = np.asarray(HandMotion()(x))
    assert y.shape == (1, n, 2 * HAND_MOTION_DIM)
    assert np.allclose(y[..., :HAND_MOTION_DIM], 0)                     # левой кисти нет
    right = y[0, :, HAND_MOTION_DIM:]
    assert np.allclose(right[0], 0)                                     # кадр без кисти
    np.testing.assert_allclose(right[6:, 6 + 1], 0.4, atol=1e-5)        # смещение y запястья за 4 кадра
    np.testing.assert_allclose(right[9:, 12 + 1], 0.8, atol=1e-5)       # за 8 кадров
    assert np.allclose(right[1:4, 6 + 1], 0)                            # 4 кадра назад кисти не было
    np.testing.assert_allclose(right[1:, 1].mean(), 0, atol=1e-5)       # положение от среднего


def test_model_shapes_and_tflite(tmp_path: Path):
    _check_model_and_tflite(tmp_path, "v1")


def test_model_v2_shapes_and_tflite(tmp_path: Path):
    _check_model_and_tflite(tmp_path, "v2")


def test_model_v3_shapes_and_tflite(tmp_path: Path):
    _check_model_and_tflite(tmp_path, "v3")


def _check_model_and_tflite(tmp_path: Path, arch: str):
    model = build_model(num_classes=5, frames=16, width=32, arch=arch)
    model.compile(optimizer="adam", loss="sparse_categorical_crossentropy")
    x = np.random.default_rng(0).normal(size=(8, 16, FEATURE_DIM)).astype(np.float32)
    model.fit(x, np.arange(8) % 5, epochs=1, verbose=0)
    probs = model.predict(x, verbose=0)
    assert probs.shape == (8, 5)
    np.testing.assert_allclose(probs.sum(1), 1, atol=1e-5)

    path = tmp_path / "model.tflite"
    assert export_tflite(model, path) > 0
    assert check_tflite(path, x, probs) < 1e-4

    model.save(tmp_path / "m.keras")
    import keras
    again = keras.models.load_model(tmp_path / "m.keras")
    np.testing.assert_allclose(again.predict(x, verbose=0), probs, atol=1e-6)


def test_transfer_weights_keeps_body_and_new_head():
    from ml.train.model import transfer_weights

    src = build_model(7, frames=8, width=16, arch="v2")
    dst = build_model(3, frames=8, width=16, arch="v2")
    copied = transfer_weights(src, dst)
    assert copied > 0
    for a, b in zip(src.layers[:-1], dst.layers[:-1]):
        for wa, wb in zip(a.get_weights(), b.get_weights()):
            np.testing.assert_array_equal(wa, wb)
    assert dst.layers[-1].get_weights()[0].shape[-1] == 3
    with pytest.raises(ValueError):
        transfer_weights(build_model(7, frames=8, width=32, arch="v2"), dst)
