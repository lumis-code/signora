"""Свои пороги по классу и разбор флагов КЛАСС=ЧИСЛО (без TensorFlow). Запуск: python -m pytest ml -q"""

import numpy as np
import pytest

from ml.train.metrics import pair_rates_into, pick_class_thresholds, verification_row, verification_table
from ml.train.train import parse_class_values


def _pair_probs():
    """Классы 0 (Ш) и 1 (Щ). Щ часто проходит как Ш со score 0.55–0.65, свои Ш уверенные."""
    probs = np.array([
        [0.95, 0.05], [0.9, 0.1], [0.85, 0.15], [0.8, 0.2],     # показали Ш
        [0.6, 0.4], [0.55, 0.45], [0.65, 0.35], [0.1, 0.9],     # показали Щ
    ])
    labels = np.array([0, 0, 0, 0, 1, 1, 1, 1])
    return probs, labels


def test_verification_row_constant_thresholds_match_table():
    probs, labels = _pair_probs()
    table = verification_table(probs, labels, [0, 1], thresholds=(0.5,), classes=["Ш", "Щ"])
    row = verification_row(probs, labels, [0, 1], np.full(2, 0.5), classes=["Ш", "Щ"])
    assert row == {k: v for k, v in table[0].items() if k != "threshold"}
    assert row["worst_pair"] == 0.75 and row["worst_pair_name"] == "Щ -> Ш"


def test_verification_row_own_threshold_for_one_class():
    probs, labels = _pair_probs()
    row = verification_row(probs, labels, [0, 1], np.array([0.7, 0.5]), classes=["Ш", "Щ"])
    assert row["worst_pair"] == 0.0                     # Щ больше не проходит как Ш
    assert row["accept"] == pytest.approx(5 / 8)        # свои Ш все прошли (≥0.8), из Щ — одно


def test_pair_rates_into():
    probs, labels = _pair_probs()
    assert pair_rates_into(probs, labels, target=0, threshold=0.5) == 0.75
    assert pair_rates_into(probs, labels, target=0, threshold=0.7) == 0.0
    assert pair_rates_into(probs[:4], labels[:4], target=0, threshold=0.5) == 0.0  # чужих нет


def test_pick_class_thresholds_raises_only_bad_target():
    probs, labels = _pair_probs()
    picked = pick_class_thresholds(probs, labels, [0, 1], base=0.5, max_pair=0.3, max_own_drop=0.1)
    assert picked == {0: 0.7}                           # самый мягкий порог выше 0.5, при котором Щ→Ш ≤ 30%


def test_pick_class_thresholds_keeps_base_when_own_drop_too_big():
    probs, labels = _pair_probs()
    probs = probs.copy()
    probs[:2, 0] = [0.62, 0.66]                         # половина своих Ш ниже 0.7
    picked = pick_class_thresholds(probs, labels, [0, 1], base=0.5, max_pair=0.3, max_own_drop=0.1)
    assert picked == {}


def test_pick_class_thresholds_nothing_when_pairs_fine():
    probs, labels = _pair_probs()
    assert pick_class_thresholds(probs, labels, [0, 1], base=0.7, max_pair=0.3, max_own_drop=0.1) == {}


def test_parse_class_values():
    assert parse_class_values(["Щ=2", "Ё=1.5"], ["Ё", "Щ"], "--class-weight") == {"Щ": 2.0, "Ё": 1.5}
    with pytest.raises(ValueError):
        parse_class_values(["Я=2"], ["Ё", "Щ"], "--class-weight")
    with pytest.raises(ValueError):
        parse_class_values(["Щ"], ["Ё", "Щ"], "--class-weight")
