"""Метрики под задачу приложения: «тот ли жест?» при известной цели.

score = вероятность целевого класса. Жест засчитан, если score >= порога.
- accept: доля правильных показов, которые засчитаны (хотим высоко,
  ложный отказ раздражает сильнее всего).
- false_accept: доля показов чужого жеста (или «ничего», no_event),
  засчитанных как целевой, в среднем по всем парам (показ, чужая буква).
- worst_pair: то же для самой похожей пары (например, показали М, а цель Т).
  Среднее прячет похожие буквы, поэтому смотрим и на худшую пару.
"""

from __future__ import annotations

import numpy as np

THRESHOLDS = (0.05, 0.1, 0.2, 0.3, 0.5, 0.7)


def verification_table(probs: np.ndarray, labels: np.ndarray, target_classes: list[int],
                       thresholds=THRESHOLDS, classes: list[str] | None = None) -> list[dict]:
    """target_classes: какие классы бывают целью в уроке (все буквы, без no_event)."""
    targets = np.array(target_classes)
    own = np.isin(labels, targets)
    own_scores = probs[own, labels[own]]
    shown = [s for s in np.unique(labels)]
    rows = []
    for t in thresholds:
        passed = probs >= t
        pair_rates = []  # (доля, показали, цель)
        for target in targets:
            for s in shown:
                if s != target:
                    pair_rates.append((float(passed[labels == s, target].mean()), int(s), int(target)))
        rates = np.array([r[0] for r in pair_rates]) if pair_rates else np.zeros(0)
        worst = max(pair_rates) if pair_rates else (0.0, -1, -1)

        def name(i: int) -> str:
            return classes[i] if classes else str(i)

        rows.append({
            "threshold": t,
            "accept": float((own_scores >= t).mean()) if len(own_scores) else 0.0,
            "false_accept": float(rates.mean()) if len(rates) else 0.0,
            "worst_pair": worst[0],
            "worst_pair_name": f"{name(worst[1])} -> {name(worst[2])}" if worst[1] >= 0 else "",
            "pairs_over_30": int((rates > 0.3).sum()),
        })
    return rows


def pick_threshold(table: list[dict], max_false_accept: float = 0.02, max_pair_false_accept: float = 0.6) -> dict:
    """Самый мягкий порог, при котором чужие жесты в среднем проходят не чаще max_false_accept
    и ни одна чужая буква не проходит чаще max_pair_false_accept."""
    ok = [r for r in table
          if r["false_accept"] <= max_false_accept and r["worst_pair"] <= max_pair_false_accept]
    return min(ok, key=lambda r: r["threshold"]) if ok else max(table, key=lambda r: r["threshold"])


def per_class_accuracy(probs: np.ndarray, labels: np.ndarray, classes: list[str]) -> dict:
    pred = probs.argmax(1)
    return {c: float((pred[labels == i] == i).mean()) for i, c in enumerate(classes) if (labels == i).any()}


def confusion(probs: np.ndarray, labels: np.ndarray, n: int) -> np.ndarray:
    m = np.zeros((n, n), dtype=np.int64)
    np.add.at(m, (labels, probs.argmax(1)), 1)
    return m
