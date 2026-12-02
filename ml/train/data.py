"""Данные для обучения: разметка, загрузка .npy, приведение к фиксированной длине, аугментации.

Только numpy. Приведение длины (resample_nearest) нужно повторить на телефоне
в recognition/, аугментации только для обучения.
"""

from __future__ import annotations

import csv
from dataclasses import dataclass, field
from pathlib import Path
from typing import Optional

import numpy as np

from ml.landmarks.normalize import FEATURE_DIM, FLAGS, LEFT_HAND, POSE, POSE_POINTS, RIGHT_HAND

RSL_ALPHABET = "АБВГДЕЁЖЗИЙКЛМНОПРСТУФХЦЧШЩЪЫЬЭЮЯ"
NO_EVENT = "no_event"

# Пары точек позы (левая, правая) среди точек 0..24, меняются местами при отражении.
POSE_MIRROR_PAIRS = [(1, 4), (2, 5), (3, 6), (7, 8), (9, 10), (11, 12), (13, 14),
                     (15, 16), (17, 18), (19, 20), (21, 22), (23, 24)]


def label_order(texts) -> list[str]:
    """Буквы по алфавиту, прочие классы после них, no_event последним."""
    present = set(texts)
    letters = [c for c in RSL_ALPHABET if c in present]
    others = sorted(present - set(letters) - {NO_EVENT})
    return letters + others + ([NO_EVENT] if NO_EVENT in present else [])


@dataclass
class Dataset:
    sequences: list[np.ndarray]          # по массиву (T_i, 204) на видео
    labels: np.ndarray                    # индекс класса
    users: np.ndarray                     # user_id, чтобы делить по людям
    is_train: np.ndarray                  # флаг train из разметки
    ids: list[str]                        # attachment_id
    classes: list[str]
    skipped: dict = field(default_factory=dict)
    source: Optional[np.ndarray] = None   # номер файла разметки (0 — основной датасет)

    def __post_init__(self):
        if self.source is None:
            self.source = np.zeros(len(self.sequences), dtype=np.int64)

    def subset(self, mask: np.ndarray) -> "Dataset":
        idx = np.flatnonzero(mask)
        return Dataset([self.sequences[i] for i in idx], self.labels[idx], self.users[idx],
                       self.is_train[idx], [self.ids[i] for i in idx], self.classes, self.skipped,
                       self.source[idx])

    def __len__(self) -> int:
        return len(self.sequences)


def read_annotations(path: Path) -> list[dict]:
    """annotations.tsv (Bukva) или annotations.csv (Slovo): разделитель определяем сами."""
    text = Path(path).read_text(encoding="utf-8")
    delimiter = "\t" if "\t" in text.splitlines()[0] else ","
    return list(csv.DictReader(text.splitlines(), delimiter=delimiter))


def _merge_annotations(paths) -> list[dict]:
    """Склеивает разметку нескольких датасетов (например, Bukva и буквы из Slovo).

    - классы берутся из первого файла, строки с другими классами пропускаются (в Slovo 1000 жестов);
    - видео, которое уже было в предыдущем файле (тот же attachment_id), пропускается;
    - train/test решает первое появление человека: кто в тесте Bukva, тот в тесте и со своими видео из Slovo.
    """
    merged, seen_ids, user_train = [], set(), {}
    classes = None
    for source, path in enumerate(paths):
        rows = read_annotations(path)
        if classes is None:
            classes = {r["text"] for r in rows}
        for r in rows:
            if r["attachment_id"] in seen_ids or r["text"] not in classes:
                continue
            seen_ids.add(r["attachment_id"])
            user = r.get("user_id", "")
            train = user_train.setdefault(user, str(r.get("train", "True")).strip().lower() == "true")
            merged.append({**r, "train": str(train), "_source": source})
    return merged


def read_label_map(path: Path) -> dict[str, str]:
    """Карта «метка датасета -> наше слово» из CSV с колонками word, slovo_label (ml/datasets/words_ch2.csv)."""
    rows = csv.DictReader(Path(path).read_text(encoding="utf-8").splitlines())
    return {r["slovo_label"]: r["word"] for r in rows}


def load_dataset(landmarks_dir: Path, annotations, limit: Optional[int] = None,
                 label_map: Optional[Path] = None) -> Dataset:
    """Склеивает разметку с .npy из extract.py (имя .npy = attachment_id).

    annotations: один файл или список файлов (см. _merge_annotations).
    label_map: оставить только жесты из карты и назвать их нашими словами.
    """
    paths = [annotations] if isinstance(annotations, (str, Path)) else list(annotations)
    rows = _merge_annotations(paths)
    if label_map is not None:
        mapping = read_label_map(label_map)
        rows = [{**r, "text": mapping[r["text"]]} for r in rows if r["text"] in mapping]
    files = {p.stem: p for p in Path(landmarks_dir).rglob("*.npy")}
    classes = label_order(r["text"] for r in rows)
    index = {c: i for i, c in enumerate(classes)}

    seqs, labels, users, train, ids, sources = [], [], [], [], [], []
    skipped = {"нет .npy": 0, "пустое": 0, "нет рук ни в одном кадре": 0}
    for r in rows:
        path = files.get(r["attachment_id"])
        if path is None:
            skipped["нет .npy"] += 1
            continue
        x = np.load(path)
        if x.ndim != 2 or x.shape[1] != FEATURE_DIM or len(x) == 0:
            skipped["пустое"] += 1
            continue
        if r["text"] != NO_EVENT and not x[:, FLAGS.start:FLAGS.start + 2].any():
            skipped["нет рук ни в одном кадре"] += 1
            continue
        seqs.append(x.astype(np.float32))
        labels.append(index[r["text"]])
        users.append(r.get("user_id", ""))
        train.append(r["train"].strip().lower() == "true")
        ids.append(r["attachment_id"])
        sources.append(r["_source"])
        if limit is not None and len(seqs) >= limit:
            break
    return Dataset(seqs, np.array(labels, dtype=np.int64), np.array(users), np.array(train, dtype=bool),
                   ids, classes, skipped, np.array(sources, dtype=np.int64))


def split_by_user(users: np.ndarray, fraction: float, seed: int = 0) -> np.ndarray:
    """Маска «в валидацию»: целые люди, примерно fraction от всех видео."""
    rng = np.random.default_rng(seed)
    unique = np.unique(users)
    rng.shuffle(unique)
    target, taken, chosen = fraction * len(users), 0, set()
    counts = {u: int((users == u).sum()) for u in unique}
    for u in unique:
        if taken >= target:
            break
        chosen.add(u)
        taken += counts[u]
    return np.isin(users, list(chosen))


def resample_nearest(x: np.ndarray, frames: int) -> np.ndarray:
    """Приводит последовательность к frames кадрам, беря ближайший кадр (без смешивания).

    Так флаги «найдено» и нули отсутствующих частей остаются честными.
    На телефоне: взять последние ~1-2 секунды кадров и сделать то же самое.
    """
    n = len(x)
    if n == 0:
        return np.zeros((frames, x.shape[1] if x.ndim == 2 else FEATURE_DIM), dtype=np.float32)
    idx = np.rint(np.linspace(0, n - 1, frames)).astype(int)
    return x[idx].astype(np.float32)


# ---------- аугментации (только при обучении) ----------

def mirror(x: np.ndarray) -> np.ndarray:
    """Зеркальное отражение: левая и правая руки меняются местами, x меняет знак.

    Так из правши получается левша (и наоборот). Буква при этом не меняется.
    """
    out = x.copy()
    left, right = x[:, LEFT_HAND].copy(), x[:, RIGHT_HAND].copy()
    out[:, LEFT_HAND], out[:, RIGHT_HAND] = right, left
    f = FLAGS.start
    out[:, f], out[:, f + 1] = x[:, f + 1], x[:, f]
    pose = out[:, POSE].reshape(len(x), POSE_POINTS, 3)
    for a, b in POSE_MIRROR_PAIRS:
        pose[:, [a, b]] = pose[:, [b, a]]
    out[:, POSE] = pose.reshape(len(x), -1)
    for sl in (LEFT_HAND, RIGHT_HAND, POSE):
        out[:, sl.start:sl.stop:3] *= -1.0  # x всех точек
    return out


def _parts(x: np.ndarray):
    """(срез, номер флага) для кистей и позы."""
    f = FLAGS.start
    return ((LEFT_HAND, f), (RIGHT_HAND, f + 1), (POSE, f + 2))


def affine(x: np.ndarray, scale: float, angle: float, shift: np.ndarray) -> np.ndarray:
    """Масштаб, поворот в плоскости кадра и сдвиг. Нули отсутствующих частей не трогаем."""
    out = x.copy()
    c, s = np.cos(angle), np.sin(angle)
    for sl, flag in _parts(x):
        present = x[:, flag] > 0.5
        if not present.any():
            continue
        pts = out[present, sl].reshape(int(present.sum()), -1, 3)
        xy = pts[..., :2] * scale
        rotated = np.stack([xy[..., 0] * c - xy[..., 1] * s, xy[..., 0] * s + xy[..., 1] * c], axis=-1)
        pts[..., :2] = rotated + shift
        pts[..., 2] *= scale
        out[present, sl] = pts.reshape(int(present.sum()), -1)
    return out


def random_crop(x: np.ndarray, rng: np.random.Generator, min_keep: float = 0.8) -> np.ndarray:
    """Случайный кусок 80–100% длины: жест не всегда попадает в окно целиком."""
    n = len(x)
    keep = max(1, int(round(n * rng.uniform(min_keep, 1.0))))
    start = int(rng.integers(0, n - keep + 1))
    return x[start:start + keep]


def without_pose(x: np.ndarray) -> np.ndarray:
    """Как будто плеч в кадре не было (камера близко): то, что получит телефон.

    normalize.py без позы во всём окне нормализует каждую кисть от её запястья
    (масштаб: запястье – основание среднего пальца по x, y). Из признаков v1 это
    пересчитывается точно: нормализация от плеч — только сдвиг и общий масштаб.
    """
    out = np.zeros_like(x)
    f = FLAGS.start
    for sl, k in ((LEFT_HAND, 0), (RIGHT_HAND, 1)):
        pts = x[:, sl].reshape(len(x), 21, 3).astype(np.float64)
        present = x[:, f + k] > 0.5
        wrist = pts[:, 0, :2]
        scale = np.linalg.norm(pts[:, 9, :2] - wrist, axis=1)
        ok = present & (scale > 1e-6)
        if not ok.any():
            continue
        hand = pts[ok].copy()
        hand[:, :, :2] = (hand[:, :, :2] - wrist[ok][:, None, :]) / scale[ok][:, None, None]
        hand[:, :, 2] = hand[:, :, 2] / scale[ok][:, None]
        out[np.flatnonzero(ok)[:, None], np.arange(sl.start, sl.stop)[None, :]] = hand.reshape(int(ok.sum()), -1)
        out[ok, f + k] = 1.0
    return out.astype(np.float32)


def augment(x: np.ndarray, rng: np.random.Generator, pose_dropout: float = 0.0) -> np.ndarray:
    x = random_crop(x, rng)
    if rng.random() < 0.5:
        x = mirror(x)
    x = affine(
        x,
        scale=float(rng.uniform(0.9, 1.1)),
        angle=float(np.deg2rad(rng.uniform(-10, 10))),
        shift=rng.uniform(-0.1, 0.1, size=2),
    )
    if pose_dropout > 0 and rng.random() < pose_dropout:
        x = without_pose(x)
    return x


def make_batch(seqs: list[np.ndarray], frames: int, rng: Optional[np.random.Generator] = None,
               pose_dropout: float = 0.0) -> np.ndarray:
    """Пачка (B, frames, 204). С rng применяются аугментации."""
    return np.stack([resample_nearest(augment(s, rng, pose_dropout) if rng is not None else s, frames) for s in seqs])
