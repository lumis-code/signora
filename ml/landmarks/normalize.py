"""Нормализация точек MediaPipe в вектор признаков (формат версии 1).

Здесь нет MediaPipe и OpenCV: только numpy. Тот же расчёт потом нужно
повторить на Kotlin в recognition/, поэтому код намеренно простой.

Формат одной строки (один кадр), float32, длина 204:

    [  0: 63]  левая кисть   21 точка x, y, z
    [ 63:126]  правая кисть  21 точка x, y, z
    [126:201]  поза          точки 0..24 (верх тела) x, y, z
    [201:204]  флаги «найдено»: левая кисть, правая кисть, поза (1.0 или 0.0)

Если часть не найдена, её координаты равны нулю, флаг равен 0.

«Левая» и «правая» означают руки самого человека в кадре (не стороны картинки).

Нормализация:
1. x и z умножаем на aspect = ширина / высота, чтобы единицы по осям были одинаковыми
   (MediaPipe отдаёт x в долях ширины, y в долях высоты).
2. Начало координат: середина между плечами (точки позы 11 и 12), только по x и y.
3. Масштаб: ширина плеч. Делим на неё x, y и z.
4. Если в кадре нет позы, берём центр и масштаб из ближайшего кадра, где поза есть.
5. Если позы нет во всём видео, каждую кисть отдельно: начало в запястье (точка 0),
   масштаб по расстоянию запястье – основание среднего пальца (точка 9).

z у кисти считается от запястья, у позы от середины бёдер (так отдаёт MediaPipe).
Мы его только масштабируем.
"""

from __future__ import annotations

from typing import Optional, Sequence

import numpy as np

FORMAT_VERSION = 1

HAND_POINTS = 21
POSE_POINTS = 25  # точки позы 0..24: голова, плечи, руки, бёдра. Ноги не нужны.
POSE_POINTS_MEDIAPIPE = 33

LEFT_HAND = slice(0, 63)
RIGHT_HAND = slice(63, 126)
POSE = slice(126, 201)
FLAGS = slice(201, 204)
FEATURE_DIM = 204

POSE_LEFT_SHOULDER = 11
POSE_RIGHT_SHOULDER = 12
HAND_WRIST = 0
HAND_MIDDLE_MCP = 9

_EPS = 1e-6

Points = Optional[np.ndarray]


def _iso(points: Points, aspect: float) -> Points:
    """Переводит x и z в единицы высоты кадра."""
    if points is None:
        return None
    p = np.asarray(points, dtype=np.float64).copy()
    p[:, 0] *= aspect
    p[:, 2] *= aspect
    return p


def _body_frame(pose: Points) -> Optional[tuple[np.ndarray, float]]:
    """Центр (x, y) и масштаб по плечам. None, если плеч нет или они слиплись."""
    if pose is None:
        return None
    left = pose[POSE_LEFT_SHOULDER, :2]
    right = pose[POSE_RIGHT_SHOULDER, :2]
    scale = float(np.linalg.norm(left - right))
    if scale < _EPS:
        return None
    return (left + right) / 2.0, scale


def _hand_frame(hand: np.ndarray) -> Optional[tuple[np.ndarray, float]]:
    """Запасной вариант: начало в запястье, масштаб по ладони."""
    wrist = hand[HAND_WRIST, :2]
    scale = float(np.linalg.norm(hand[HAND_MIDDLE_MCP, :2] - wrist))
    if scale < _EPS:
        return None
    return wrist, scale


def _apply(points: np.ndarray, center: np.ndarray, scale: float) -> np.ndarray:
    out = points.copy()
    out[:, :2] = (out[:, :2] - center) / scale
    out[:, 2] = out[:, 2] / scale
    return out


def _fill_nearest(frames: list[Optional[tuple[np.ndarray, float]]]) -> list[Optional[tuple[np.ndarray, float]]]:
    """Пустые кадры получают центр и масштаб ближайшего кадра с позой."""
    valid = [i for i, f in enumerate(frames) if f is not None]
    if not valid:
        return frames
    valid_arr = np.array(valid)
    filled = []
    for i, f in enumerate(frames):
        if f is not None:
            filled.append(f)
            continue
        j = int(np.searchsorted(valid_arr, i))
        candidates = [valid_arr[k] for k in (j - 1, j) if 0 <= k < len(valid_arr)]
        nearest = min(candidates, key=lambda c: abs(c - i))
        filled.append(frames[nearest])
    return filled


def normalize_sequence(
    left_hands: Sequence[Points],
    right_hands: Sequence[Points],
    poses: Sequence[Points],
    aspect: float,
) -> np.ndarray:
    """Собирает признаки для всего видео.

    left_hands, right_hands: по элементу на кадр, массив (21, 3) или None.
    poses: по элементу на кадр, массив (33, 3) или (25, 3), или None.
    Координаты как у MediaPipe: x, y в долях кадра, z в масштабе x.
    aspect: ширина кадра / высота кадра.

    Возвращает массив float32 формы (T, 204).
    """
    n = len(poses)
    if not (len(left_hands) == len(right_hands) == n):
        raise ValueError("left_hands, right_hands и poses должны быть одной длины")

    lefts = [_iso(h, aspect) for h in left_hands]
    rights = [_iso(h, aspect) for h in right_hands]
    pose_pts = [_iso(p[:POSE_POINTS] if p is not None else None, aspect) for p in poses]

    own_frames = [_body_frame(p) for p in pose_pts]
    body_frames = _fill_nearest(own_frames)
    has_body = any(f is not None for f in body_frames)

    out = np.zeros((n, FEATURE_DIM), dtype=np.float32)
    for t in range(n):
        for hand, sl, flag in ((lefts[t], LEFT_HAND, 0), (rights[t], RIGHT_HAND, 1)):
            if hand is None:
                continue
            frame = body_frames[t] if has_body else _hand_frame(hand)
            if frame is None:
                continue
            out[t, sl] = _apply(hand, *frame).reshape(-1)
            out[t, FLAGS.start + flag] = 1.0

        # Позу пишем, только если в этом кадре свои плечи нормальные.
        if pose_pts[t] is not None and own_frames[t] is not None:
            out[t, POSE] = _apply(pose_pts[t], *body_frames[t]).reshape(-1)
            out[t, FLAGS.start + 2] = 1.0
    return out
