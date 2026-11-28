"""Маленькая модель для последовательности точек: 1D-свёртки по времени + GRU.

Вход: (frames, 204) после resample_nearest. Скорости (разница соседних кадров)
модель считает сама, поэтому телефону нужно подать только точки.
Выход: вероятности классов (softmax).
"""

from __future__ import annotations

import keras
from keras import layers, ops

from ml.landmarks.normalize import FEATURE_DIM


@keras.saving.register_keras_serializable(package="signora")
class AddVelocity(layers.Layer):
    """[x, x_t - x_{t-1}]: к координатам добавляем скорость. В первом кадре скорость 0."""

    def call(self, x):
        prev = ops.concatenate([x[:, :1], x[:, :-1]], axis=1)
        return ops.concatenate([x, x - prev], axis=-1)


def build_model(num_classes: int, frames: int = 32, width: int = 128, dropout: float = 0.3) -> keras.Model:
    inputs = keras.Input(shape=(frames, FEATURE_DIM), name="landmarks")
    x = AddVelocity(name="velocity")(inputs)
    x = layers.Dense(width, activation="gelu")(x)
    x = layers.LayerNormalization()(x)
    for kernel in (5, 5, 3):
        y = layers.Conv1D(width, kernel, padding="same", activation="gelu")(x)
        y = layers.Dropout(dropout / 2)(y)
        x = layers.LayerNormalization()(x + y)
    # unroll=True: длина входа всегда frames, GRU разворачивается в обычные операции,
    # и TFLite обходится встроенными операциями (без Select TF ops на телефоне).
    x = layers.GRU(width, unroll=True)(x)
    x = layers.Dropout(dropout)(x)
    outputs = layers.Dense(num_classes, activation="softmax", name="probs")(x)
    return keras.Model(inputs, outputs, name="sign_classifier")
