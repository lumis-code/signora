"""Метрики под задачу приложения: «тот ли жест?» при известной цели.

score = вероятность целевого класса. Жест засчитан, если score >= порога.
- accept: доля правильных показов, которые засчитаны (хотим высоко,
  ложный отказ раздражает сильнее всего).
- false_accept: доля показов чужого жеста (или «ничего», no_event),
  засчитанных как целевой. Считаем по всем парам (показ, чужая буква).
"""

from __future__ import annotations

import numpy as np

THRESHOLDS = (0.05, 0.1, 0.2, 0.3, 0.5, 0.7)


def verification_table(probs: np.ndarray, labels: np.ndarray, target_classes: list[int],
                       thresholds=THRESHOLDS) -> list[dict]:
    """target_classes: какие классы бывают целью в уроке (все буквы, без no_event)."""
    targets = np.array(target_classes)
    own = np.isin(labels, targets)
    own_scores = probs[own, labels[own]]
    # Для каждого показа берём все буквы, кроме показанной.
    wrong = probs[:, targets]
    wrong_mask = targets[None, :] != labels[:, None]
    wrong_scores = wrong[wrong_mask]
    rows = []
    for t in thresholds:
        rows.append({
            "threshold": t,
            "accept": float((own_scores >= t).mean()) if len(own_scores) else 0.0,
            "false_accept": float((wrong_scores >= t).mean()) if len(wrong_scores) else 0.0,
        })
    return rows


def pick_threshold(table: list[dict], max_false_accept: float = 0.02) -> dict:
    """Самый мягкий порог, при котором чужие жесты проходят не чаще max_false_accept."""
    ok = [r for r in table if r["false_accept"] <= max_false_accept]
    return min(ok, key=lambda r: r["threshold"]) if ok else max(table, key=lambda r: r["threshold"])


def per_class_accuracy(probs: np.ndarray, labels: np.ndarray, classes: list[str]) -> dict:
    pred = probs.argmax(1)
    return {c: float((pred[labels == i] == i).mean()) for i, c in enumerate(classes) if (labels == i).any()}


def confusion(probs: np.ndarray, labels: np.ndarray, n: int) -> np.ndarray:
    m = np.zeros((n, n), dtype=np.int64)
    np.add.at(m, (labels, probs.argmax(1)), 1)
    return m
