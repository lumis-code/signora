"""Видео -> точки MediaPipe (Hand и Pose Landmarker) -> нормализация -> .npy

Запуск из корня репозитория:

    python -m ml.landmarks.extract --in ml/data/raw/slovo --out ml/data/landmarks/slovo

На каждое видео сохраняются два файла с тем же относительным путём:
    <имя>.npy   float32 (T, 204), формат описан в ml/landmarks/normalize.py
    <имя>.json  fps, число кадров, размер, доля кадров с найденными руками и позой

Уже обработанные видео пропускаются (удобно, если Colab отключился посреди работы).
"""

from __future__ import annotations

import argparse
import json
import sys
import time
import urllib.request
from pathlib import Path
from typing import Optional

import cv2
import mediapipe as mp
import numpy as np
from mediapipe.tasks import python as mp_python
from mediapipe.tasks.python import vision

from ml.landmarks.normalize import FEATURE_DIM, FLAGS, FORMAT_VERSION, HAND_POINTS, normalize_sequence

_MODELS_BASE = "https://storage.googleapis.com/mediapipe-models"
MODEL_URLS = {
    "hand": f"{_MODELS_BASE}/hand_landmarker/hand_landmarker/float16/latest/hand_landmarker.task",
    "pose_lite": f"{_MODELS_BASE}/pose_landmarker/pose_landmarker_lite/float16/latest/pose_landmarker_lite.task",
    "pose_full": f"{_MODELS_BASE}/pose_landmarker/pose_landmarker_full/float16/latest/pose_landmarker_full.task",
    "pose_heavy": f"{_MODELS_BASE}/pose_landmarker/pose_landmarker_heavy/float16/latest/pose_landmarker_heavy.task",
}

# Две кисти считаем одной, если их точки в среднем ближе 5% кадра друг к другу.
DUPLICATE_HAND_GAP = 0.05

# Сторону кисти берём по позе, если запястье позы видно (visibility >= 0.5)
# и кисть от него не дальше половины ширины плеч.
POSE_LEFT_SHOULDER, POSE_RIGHT_SHOULDER = 11, 12
POSE_LEFT_WRIST, POSE_RIGHT_WRIST = 15, 16
POSE_MIN_VISIBILITY = 0.5
POSE_MATCH_RADIUS = 0.5

VIDEO_EXTENSIONS = {".mp4", ".mov", ".avi", ".mkv", ".webm", ".m4v"}


def ensure_model(key: str, models_dir: Path) -> Path:
    """Скачивает модель MediaPipe с серверов Google, если её ещё нет."""
    url = MODEL_URLS[key]
    path = models_dir / url.rsplit("/", 1)[-1]
    if not path.exists():
        models_dir.mkdir(parents=True, exist_ok=True)
        print(f"Скачиваю {path.name} ...", flush=True)
        tmp = path.with_suffix(".part")
        urllib.request.urlretrieve(url, tmp)
        tmp.replace(path)
    return path


def make_landmarkers(hand_model: Path, pose_model: Path):
    """Новые детекторы на каждое видео: в режиме VIDEO они помнят прошлые кадры."""
    hand = vision.HandLandmarker.create_from_options(
        vision.HandLandmarkerOptions(
            base_options=mp_python.BaseOptions(model_asset_path=str(hand_model)),
            running_mode=vision.RunningMode.VIDEO,
            num_hands=2,
        )
    )
    pose = vision.PoseLandmarker.create_from_options(
        vision.PoseLandmarkerOptions(
            base_options=mp_python.BaseOptions(model_asset_path=str(pose_model)),
            running_mode=vision.RunningMode.VIDEO,
            num_poses=1,
        )
    )
    return hand, pose


def _to_array(landmarks, visibility: bool = False) -> np.ndarray:
    if visibility:
        return np.array([[lm.x, lm.y, lm.z, lm.visibility or 0.0] for lm in landmarks], dtype=np.float64)
    return np.array([[lm.x, lm.y, lm.z] for lm in landmarks], dtype=np.float64)


def _side_from_pose(hand: np.ndarray, pose: np.ndarray, aspect: float) -> Optional[str]:
    """Сторона кисти по позе: рядом с каким хорошо видимым запястьем позы она лежит."""
    scale = np.array([aspect, 1.0])
    shoulders = np.linalg.norm((pose[POSE_LEFT_SHOULDER, :2] - pose[POSE_RIGHT_SHOULDER, :2]) * scale)
    if shoulders < 1e-6:
        return None
    wrist = hand[0, :2]
    best, best_d = None, POSE_MATCH_RADIUS * shoulders
    for index, side in ((POSE_LEFT_WRIST, "left"), (POSE_RIGHT_WRIST, "right")):
        if pose[index, 3] < POSE_MIN_VISIBILITY:
            continue
        d = np.linalg.norm((wrist - pose[index, :2]) * scale)
        if d <= best_d:
            best, best_d = side, d
    return best


def assign_hands(
    result, pose: Optional[np.ndarray] = None, aspect: float = 1.0
) -> tuple[Optional[np.ndarray], Optional[np.ndarray]]:
    """Раскладывает найденные кисти по рукам человека: (левая, правая).

    Кадр должен быть обычным, не зеркальным (зеркальные видео разворачиваем заранее).
    pose: точки позы (33, 4) с видимостью или None. aspect: ширина / высота кадра.

    1. Метка MediaPipe. Проверено на видео (mediapipe 1.2): в обычном видео "Left"
       это левая рука человека. Если у обеих кистей одна метка, решаем по положению:
       правая рука человека левее на картинке.
    2. Метка иногда ошибается (ладонь к камере, рука у края кадра). Поэтому если кисть
       лежит рядом с хорошо видимым запястьем позы, сторону берём по позе.
    """
    hands = []
    for landmarks, handedness in zip(result.hand_landmarks, result.handedness):
        pts = _to_array(landmarks)
        if pts.shape != (HAND_POINTS, 3):
            continue
        hands.append((pts, handedness[0].category_name, handedness[0].score))

    # Иногда MediaPipe находит одну и ту же кисть дважды. Оставляем более уверенную.
    if len(hands) == 2:
        gap = np.linalg.norm(hands[0][0][:, :2] - hands[1][0][:, :2], axis=1).mean()
        if gap < DUPLICATE_HAND_GAP:
            hands = [max(hands, key=lambda h: h[2])]

    sides = ["left" if label == "Left" else "right" for _, label, _ in hands]
    if len(hands) == 2 and sides[0] == sides[1]:
        right_first = hands[0][0][0, 0] < hands[1][0][0, 0]
        sides = ["right", "left"] if right_first else ["left", "right"]

    if pose is not None:
        by_pose = [_side_from_pose(pts, pose, aspect) or side for (pts, _, _), side in zip(hands, sides)]
        if len(by_pose) < 2 or by_pose[0] != by_pose[1]:
            sides = by_pose

    left = right = None
    for (pts, _, _), side in zip(hands, sides):
        if side == "left":
            left = pts
        else:
            right = pts
    return left, right


def process_video(
    video: Path,
    hand_model: Path,
    pose_model: Path,
    fps_out: Optional[float],
    mirror: bool,
    source_mirrored: bool,
) -> tuple[np.ndarray, dict]:
    cap = cv2.VideoCapture(str(video))
    if not cap.isOpened():
        raise RuntimeError(f"не удалось открыть видео {video}")
    fps_src = cap.get(cv2.CAP_PROP_FPS) or 0.0
    if fps_src <= 1e-3 or fps_src > 1000:
        fps_src = 30.0
    width = int(cap.get(cv2.CAP_PROP_FRAME_WIDTH))
    height = int(cap.get(cv2.CAP_PROP_FRAME_HEIGHT))
    if fps_out is not None and fps_out >= fps_src:
        fps_out = None  # повышать частоту не умеем, берём все кадры

    hand_lm, pose_lm = make_landmarkers(hand_model, pose_model)
    lefts, rights, poses = [], [], []
    period_ms = 1000.0 / fps_out if fps_out else 0.0
    next_ms, last_ts, index = 0.0, -1, 0
    try:
        while True:
            ok, frame = cap.read()
            if not ok:
                break
            t_ms = index * 1000.0 / fps_src
            index += 1
            if fps_out:
                if t_ms + 1e-6 < next_ms:
                    continue
                while next_ms <= t_ms + 1e-6:
                    next_ms += period_ms

            # Зеркальное видео разворачиваем в обычное. --mirror (левши) разворачивает ещё раз.
            if mirror != source_mirrored:
                frame = cv2.flip(frame, 1)
            if width == 0 or height == 0:
                height, width = frame.shape[:2]
            rgb = cv2.cvtColor(frame, cv2.COLOR_BGR2RGB)
            image = mp.Image(image_format=mp.ImageFormat.SRGB, data=rgb)
            ts = max(int(round(t_ms)), last_ts + 1)  # MediaPipe требует строго растущее время
            last_ts = ts

            pose_res = pose_lm.detect_for_video(image, ts)
            pose = _to_array(pose_res.pose_landmarks[0], visibility=True) if pose_res.pose_landmarks else None
            left, right = assign_hands(hand_lm.detect_for_video(image, ts), pose, aspect=width / height)
            lefts.append(left)
            rights.append(right)
            poses.append(pose[:, :3] if pose is not None else None)
    finally:
        cap.release()
        hand_lm.close()
        pose_lm.close()

    aspect = width / height if height else 1.0
    features = normalize_sequence(lefts, rights, poses, aspect=aspect)
    n = len(features)
    flags = features[:, FLAGS] if n else np.zeros((0, 3), dtype=np.float32)
    meta = {
        "format_version": FORMAT_VERSION,
        "feature_dim": FEATURE_DIM,
        "fps_source": round(fps_src, 3),
        "fps": round(fps_out or fps_src, 3),
        "frames": n,
        "width": width,
        "height": height,
        "mirror": mirror,
        "source_mirrored": source_mirrored,
        "pose_model": pose_model.name,
        "left_hand_ratio": round(float(flags[:, 0].mean()), 3) if n else 0.0,
        "right_hand_ratio": round(float(flags[:, 1].mean()), 3) if n else 0.0,
        "pose_ratio": round(float(flags[:, 2].mean()), 3) if n else 0.0,
    }
    return features, meta


def find_videos(src: Path, ids: Optional[set[str]] = None) -> tuple[Path, list[Path]]:
    """Видео в папке (по порядку путей). ids: взять только видео с такими именами без расширения."""
    if src.is_file():
        return src.parent, [src]
    videos = sorted(p for p in src.rglob("*") if p.suffix.lower() in VIDEO_EXTENSIONS)
    if ids is not None:
        videos = [v for v in videos if v.stem in ids]
    return src, videos


def main(argv: Optional[list[str]] = None) -> int:
    # Консоль Windows по умолчанию не в UTF-8 и падает на русских сообщениях.
    for stream in (sys.stdout, sys.stderr):
        if hasattr(stream, "reconfigure"):
            stream.reconfigure(encoding="utf-8", errors="replace")

    parser = argparse.ArgumentParser(description="Видео -> точки MediaPipe -> .npy")
    parser.add_argument("--in", dest="src", type=Path, required=True, help="видеофайл или папка с видео")
    parser.add_argument("--out", type=Path, required=True, help="папка для .npy и .json")
    parser.add_argument("--models-dir", type=Path, default=Path("ml/data/models"), help="куда скачать модели MediaPipe")
    parser.add_argument("--pose-model", choices=["lite", "full", "heavy"], default="full")
    parser.add_argument("--fps", type=float, default=None, help="проредить до этой частоты кадров (по умолчанию все кадры)")
    parser.add_argument("--mirror", action="store_true", help="отразить видео (левши: ведущая рука станет правой)")
    parser.add_argument("--source-mirrored", action="store_true", help="видео уже зеркальное (записано как селфи)")
    parser.add_argument("--overwrite", action="store_true", help="пересчитать уже обработанные видео")
    parser.add_argument("--limit", type=int, default=None, help="обработать только первые N видео")
    parser.add_argument("--shard", default=None, metavar="K/N",
                        help="взять только свою часть видео (K из N, с нуля), чтобы запустить N процессов параллельно")
    parser.add_argument("--ids", type=Path, default=None,
                        help="файл со списком имён видео без расширения (по одному в строке): взять только их")
    args = parser.parse_args(argv)

    if not args.src.exists():
        print(f"Нет такого файла или папки: {args.src}", file=sys.stderr)
        return 2
    ids = None
    if args.ids is not None:
        ids = {line.strip() for line in args.ids.read_text(encoding="utf-8").splitlines() if line.strip()}
    root, videos = find_videos(args.src, ids)
    if args.limit is not None:
        videos = videos[: args.limit]
    if args.shard:
        try:
            k, n = (int(v) for v in args.shard.split("/"))
            assert 0 <= k < n
        except (ValueError, AssertionError):
            print(f"--shard нужно в виде K/N, 0 <= K < N, а не {args.shard}", file=sys.stderr)
            return 2
        videos = videos[k::n]
    if not videos:
        print(f"В {args.src} нет видео ({', '.join(sorted(VIDEO_EXTENSIONS))})", file=sys.stderr)
        return 1

    hand_model = ensure_model("hand", args.models_dir)
    pose_model = ensure_model(f"pose_{args.pose_model}", args.models_dir)

    done = skipped = failed = 0
    started = time.time()
    for i, video in enumerate(videos, 1):
        rel = video.relative_to(root)
        out_npy = (args.out / rel).with_suffix(".npy")
        if out_npy.exists() and not args.overwrite:
            skipped += 1
            continue
        try:
            features, meta = process_video(
                video, hand_model, pose_model, args.fps, args.mirror, args.source_mirrored
            )
        except Exception as exc:  # одно битое видео не должно останавливать весь датасет
            failed += 1
            print(f"[{i}/{len(videos)}] ОШИБКА {rel}: {exc}", file=sys.stderr, flush=True)
            continue
        if len(features) == 0:
            failed += 1
            print(f"[{i}/{len(videos)}] ПУСТО {rel}: ни одного кадра", file=sys.stderr, flush=True)
            continue
        out_npy.parent.mkdir(parents=True, exist_ok=True)
        np.save(out_npy, features)
        meta["source"] = rel.as_posix()
        out_npy.with_suffix(".json").write_text(json.dumps(meta, ensure_ascii=False, indent=2), encoding="utf-8")
        done += 1
        print(
            f"[{i}/{len(videos)}] {rel}: {meta['frames']} кадров, "
            f"руки Л {meta['left_hand_ratio']:.0%} П {meta['right_hand_ratio']:.0%}, поза {meta['pose_ratio']:.0%}",
            flush=True,
        )

    minutes = (time.time() - started) / 60
    print(f"Готово: {done} новых, {skipped} уже были, {failed} с ошибками. {minutes:.1f} мин.")
    return 0 if failed == 0 else 1


if __name__ == "__main__":
    sys.exit(main())
