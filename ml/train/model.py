"""Маленькая модель для последовательности точек: 1D-свёртки по времени + GRU.

Вход: (frames, 204) после resample_nearest — формат признаков v1, одинаковый для всех версий.
Всё дополнительное модель считает сама, поэтому телефону нужно подать только точки:
- скорости (разница соседних кадров) — во всех версиях;
- форма кисти (углы сгиба пальцев, расстояния между кончиками) — в архитектурах "v2" и "v3";
- движение кисти за несколько кадров (Щ = Ш с движением вниз, Ё = Е с покачиванием) — в "v3".
Выход: вероятности классов (softmax).
"""

from __future__ import annotations

import keras
from keras import layers, ops

from ml.landmarks.normalize import FEATURE_DIM, FLAGS, LEFT_HAND, RIGHT_HAND

ARCHITECTURES = ("v1", "v2", "v3")

# Точки кисти MediaPipe: 0 запястье, 1–4 большой, 5–8 указательный, 9–12 средний, 13–16 безымянный, 17–20 мизинец.
_FINGERS = [[0, 1, 2, 3, 4], [0, 5, 6, 7, 8], [0, 9, 10, 11, 12], [0, 13, 14, 15, 16], [0, 17, 18, 19, 20]]
_TIPS = [4, 8, 12, 16, 20]
_TIP_PAIRS = [(a, b) for i, a in enumerate(_TIPS) for b in _TIPS[i + 1:]]
_THUMB_TO_BASES = [(4, 5), (4, 9), (4, 13), (4, 17)]  # где лежит большой палец: отличает А, М, Т, Н...
HAND_SHAPE_DIM = 15 + len(_TIP_PAIRS) + len(_TIPS) + len(_THUMB_TO_BASES)  # 34 на кисть


@keras.saving.register_keras_serializable(package="signora")
class AddVelocity(layers.Layer):
    """[x, x_t - x_{t-1}]: к координатам добавляем скорость. В первом кадре скорость 0."""

    def call(self, x):
        prev = ops.concatenate([x[:, :1], x[:, :-1]], axis=1)
        return ops.concatenate([x, x - prev], axis=-1)


@keras.saving.register_keras_serializable(package="signora")
class HandShape(layers.Layer):
    """Признаки формы кисти, не зависящие от положения и размера руки.

    На каждую кисть 34 числа:
    - 15 косинусов углов сгиба (3 сустава × 5 пальцев);
    - 10 расстояний между кончиками пальцев, 5 от кончиков до запястья,
      4 от кончика большого пальца до оснований остальных — всё в размерах ладони.
    Если кисти нет в кадре, все её признаки 0.
    Только простые операции (умножение, сумма, корень), поэтому TFLite обходится встроенными.
    """

    def __init__(self, eps: float = 1e-6, **kwargs):
        super().__init__(**kwargs)
        self.eps = eps

    def _hand(self, pts, flag):
        # pts: (B, T, 21, 3); flag: (B, T, 1)
        def point(i):
            return pts[:, :, i, :]

        def norm(v):
            return ops.sqrt(ops.sum(v * v, axis=-1) + self.eps)

        palm = norm(point(9) - point(0))
        feats = []
        for chain in _FINGERS:
            for j in range(1, 4):
                a = point(chain[j - 1]) - point(chain[j])
                b = point(chain[j + 1]) - point(chain[j])
                feats.append(ops.sum(a * b, axis=-1) / (norm(a) * norm(b)))
        for a, b in _TIP_PAIRS:
            feats.append(norm(point(a) - point(b)) / palm)
        for tip in _TIPS:
            feats.append(norm(point(tip) - point(0)) / palm)
        for a, b in _THUMB_TO_BASES:
            feats.append(norm(point(a) - point(b)) / palm)
        return ops.stack(feats, axis=-1) * flag

    def call(self, x):
        frames = x.shape[1]
        left = ops.reshape(x[:, :, LEFT_HAND.start:LEFT_HAND.stop], (-1, frames, 21, 3))
        right = ops.reshape(x[:, :, RIGHT_HAND.start:RIGHT_HAND.stop], (-1, frames, 21, 3))
        f = FLAGS.start
        return ops.concatenate([
            self._hand(left, x[:, :, f:f + 1]),
            self._hand(right, x[:, :, f + 1:f + 2]),
        ], axis=-1)

    def get_config(self):
        return {**super().get_config(), "eps": self.eps}


_MOTION_POINTS = [0, 9]  # запястье и основание среднего пальца
MOTION_STEPS = (4, 8)
HAND_MOTION_DIM = len(_MOTION_POINTS) * 3 * (1 + len(MOTION_STEPS))  # 18 на кисть


@keras.saving.register_keras_serializable(package="signora")
class HandMotion(layers.Layer):
    """Движение кисти на масштабе нескольких кадров.

    AddVelocity видит только разницу соседних кадров; медленный жест (Щ: Ш с движением вниз)
    в ней почти не виден. На каждую кисть 18 чисел, для запястья и основания среднего пальца:
    - положение относительно среднего положения этой кисти за весь вход;
    - смещение за 4 и за 8 кадров (0, если кисти не было в одном из двух кадров).
    Если кисти нет в кадре, все её признаки 0.
    """

    def __init__(self, eps: float = 1e-6, **kwargs):
        super().__init__(**kwargs)
        self.eps = eps

    def _hand(self, x, hand: slice, flag):
        # flag: (B, T, 1)
        pts = ops.concatenate([x[:, :, hand.start + 3 * i:hand.start + 3 * i + 3] for i in _MOTION_POINTS], axis=-1)
        mean = ops.sum(pts * flag, axis=1, keepdims=True) / (ops.sum(flag, axis=1, keepdims=True) + self.eps)
        feats = [(pts - mean) * flag]
        for k in MOTION_STEPS:
            prev = ops.concatenate([pts[:, :1]] * k + [pts[:, :-k]], axis=1)
            prev_flag = ops.concatenate([flag[:, :1] * 0] * k + [flag[:, :-k]], axis=1)
            feats.append((pts - prev) * flag * prev_flag)
        return ops.concatenate(feats, axis=-1)

    def call(self, x):
        f = FLAGS.start
        return ops.concatenate([
            self._hand(x, LEFT_HAND, x[:, :, f:f + 1]),
            self._hand(x, RIGHT_HAND, x[:, :, f + 1:f + 2]),
        ], axis=-1)

    def get_config(self):
        return {**super().get_config(), "eps": self.eps}


def build_model(num_classes: int, frames: int = 32, width: int = 128, dropout: float = 0.3,
                arch: str = "v1") -> keras.Model:
    if arch not in ARCHITECTURES:
        raise ValueError(f"arch должен быть одним из {ARCHITECTURES}")
    inputs = keras.Input(shape=(frames, FEATURE_DIM), name="landmarks")
    x = AddVelocity(name="velocity")(inputs)
    if arch in ("v2", "v3"):
        x = layers.Concatenate(name="with_hand_shape")([x, HandShape(name="hand_shape")(inputs)])
    if arch == "v3":
        x = layers.Concatenate(name="with_hand_motion")([x, HandMotion(name="hand_motion")(inputs)])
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
    return keras.Model(inputs, outputs, name=f"sign_classifier_{arch}")


def transfer_weights(src: keras.Model, dst: keras.Model) -> int:
    """Копирует веса из предобученной модели во все слои, кроме последнего (классы другие).

    Модели должны быть одной архитектуры (arch, width, frames). Возвращает число скопированных слоёв.
    """
    if len(src.layers) != len(dst.layers):
        raise ValueError("разные архитектуры: другое число слоёв")
    copied = 0
    for a, b in zip(src.layers[:-1], dst.layers[:-1]):
        wa, wb = a.get_weights(), b.get_weights()
        if [w.shape for w in wa] != [w.shape for w in wb]:
            raise ValueError(f"разные формы весов в слое {b.name}")
        if wa:
            b.set_weights(wa)
            copied += 1
    return copied
