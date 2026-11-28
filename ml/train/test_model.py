"""Модель собирается, обучается шаг, конвертируется в TFLite и даёт те же ответы.

Нужен TensorFlow, без него тесты пропускаются.
"""

from pathlib import Path

import numpy as np
import pytest

tf = pytest.importorskip("tensorflow")

from ml.landmarks.normalize import FEATURE_DIM  # noqa: E402
from ml.train.model import AddVelocity, build_model  # noqa: E402
from ml.train.train import check_tflite, export_tflite  # noqa: E402


def test_velocity_layer():
    x = np.arange(2 * 3 * 2, dtype=np.float32).reshape(2, 3, 2)
    y = np.asarray(AddVelocity()(x))
    assert y.shape == (2, 3, 4)
    np.testing.assert_allclose(y[:, 0, 2:], 0)                    # в первом кадре скорость 0
    np.testing.assert_allclose(y[:, 1:, 2:], x[:, 1:] - x[:, :-1])


def test_model_shapes_and_tflite(tmp_path: Path):
    model = build_model(num_classes=5, frames=16, width=32)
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
