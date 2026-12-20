"""Метрики под задачу приложения: «тот ли жест?» при известной цели.

score = вероятность целевого класса. Жест засчитан, если score >= порога.
- accept: доля правильных показов, которые засчитаны (хотим высоко,
  ложный отказ раздражает сильнее всего).
- false_accept: доля показов чужого жеста (или «ничего», no_event),
  засчитанных как целевой, в среднем по всем парам (показ, чужая буква).
- worst_pair: то же для самой похожей пары (например, показали М, а цель Т).
  Среднее прячет похожие буквы, поэтому смотрим и на худшую пару.

Порог может быть свой у класса (class_thresholds в labels.json): тогда для цели c
жест засчитан, если score >= порога c.
"""

from __future__ import annotations

import numpy as np

THRESHOLDS = (0.05, 0.1, 0.2, 0.3, 0.5, 0.7)


def verification_row(probs: np.ndarray, labels: np.ndarray, target_classes: list[int],
                     thresholds: np.ndarray, classes: list[str] | None = None) -> dict:
    """Одна строка таблицы. thresholds: порог для каждого класса (длина = число классов)."""
    targets = np.array(target_classes)
    thresholds = np.asarray(thresholds, dtype=np.float64)
    own = np.isin(labels, targets)
    own_scores = probs[own, labels[own]]
    passed = probs >= thresholds[None, :]
    pair_rates = []  # (доля, показали, цель)
    for target in targets:
        for s in np.unique(labels):
            if s != target:
                pair_rates.append((float(passed[labels == s, target].mean()), int(s), int(target)))
    rates = np.array([r[0] for r in pair_rates]) if pair_rates else np.zeros(0)
    worst = max(pair_rates) if pair_rates else (0.0, -1, -1)

    def name(i: int) -> str:
        return classes[i] if classes else str(i)

    return {
        "accept": float((own_scores >= thresholds[labels[own]]).mean()) if len(own_scores) else 0.0,
        "false_accept": float(rates.mean()) if len(rates) else 0.0,
        "worst_pair": worst[0],
        "worst_pair_name": f"{name(worst[1])} -> {name(worst[2])}" if worst[1] >= 0 else "",
        "pairs_over_30": int((rates > 0.3).sum()),
    }


def verification_table(probs: np.ndarray, labels: np.ndarray, target_classes: list[int],
                       thresholds=THRESHOLDS, classes: list[str] | None = None) -> list[dict]:
    """target_classes: какие классы бывают целью в уроке (все буквы, без no_event)."""
    n = probs.shape[1]
    return [{"threshold": t, **verification_row(probs, labels, target_classes, np.full(n, t), classes)}
            for t in thresholds]


def pick_threshold(table: list[dict], max_false_accept: float = 0.02, max_pair_false_accept: float = 0.6) -> dict:
    """Самый мягкий порог, при котором чужие жесты в среднем проходят не чаще max_false_accept
    и ни одна чужая буква не проходит чаще max_pair_false_accept."""
    ok = [r for r in table
          if r["false_accept"] <= max_false_accept and r["worst_pair"] <= max_pair_false_accept]
    return min(ok, key=lambda r: r["threshold"]) if ok else max(table, key=lambda r: r["threshold"])


def pair_rates_into(probs: np.ndarray, labels: np.ndarray, target: int, threshold: float) -> float:
    """Самая большая доля показов чужого класса, засчитанных как target при этом пороге."""
    rates = [float((probs[labels == s, target] >= threshold).mean()) for s in np.unique(labels) if s != target]
    return max(rates) if rates else 0.0


def pick_class_thresholds(probs: np.ndarray, labels: np.ndarray, target_classes: list[int], base: float,
                          max_pair: float, max_own_drop: float,
                          candidates=(0.6, 0.7, 0.8, 0.9)) -> dict[int, float]:
    """Свои пороги только там, где общий порог base пропускает похожую букву чаще max_pair.

    Для такой цели берём самый мягкий порог выше base, при котором худшая пара в неё
    не выше max_pair, а свои засчитываются не больше чем на max_own_drop реже, чем при base.
    Если такого нет, порог цели не меняем. Пороги ниже base не ставим: правило про чужих
    в среднем (≤ 2%) тогда не нарушится. Возвращает {класс: порог} только для изменённых.
    """
    result = {}
    for target in target_classes:
        own = probs[labels == target, target]
        if len(own) == 0 or pair_rates_into(probs, labels, target, base) <= max_pair:
            continue
        own_base = float((own >= base).mean())
        for t in sorted(c for c in candidates if c > base):
            if pair_rates_into(probs, labels, target, t) <= max_pair:
                if own_base - float((own >= t).mean()) <= max_own_drop:
                    result[int(target)] = float(t)
                break
    return result


def per_class_accuracy(probs: np.ndarray, labels: np.ndarray, classes: list[str]) -> dict:
    pred = probs.argmax(1)
    return {c: float((pred[labels == i] == i).mean()) for i, c in enumerate(classes) if (labels == i).any()}


def confusion(probs: np.ndarray, labels: np.ndarray, n: int) -> np.ndarray:
    m = np.zeros((n, n), dtype=np.int64)
    np.add.at(m, (labels, probs.argmax(1)), 1)
    return m
