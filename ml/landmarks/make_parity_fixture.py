"""Эталон для проверки, что recognition/ (Kotlin) считает признаки так же, как Python.

Берёт настоящие кадры видео, сохраняет сырые точки MediaPipe (то, что получит
телефон) и признаки v1, которые из них получает Python. Добавляет искусственные
трудные случаи: нет позы, две кисти с одной меткой, дубль кисти, кадр без рук.

    python -m ml.landmarks.make_parity_fixture --in ml/data/raw/bukva/trimmed \
        --out recognition/src/test/resources/parity_v1.json --videos 3
"""

from __future__ import annotations

import argparse
import json
import sys
from pathlib import Path
from types import SimpleNamespace

import numpy as np

from ml.landmarks.extract import _side_from_pose, assign_hands, ensure_model, make_landmarkers
from ml.landmarks.normalize import FORMAT_VERSION, normalize_sequence


def _frame_from_mediapipe(hand_res, pose_res) -> dict:
    hands = [
        {"label": h[0].category_name, "score": round(float(h[0].score), 6),
         "points": [[float(p.x), float(p.y), float(p.z)] for p in lms]}
        for lms, h in zip(hand_res.hand_landmarks, hand_res.handedness)
    ]
    pose = None
    if pose_res.pose_landmarks:
        pose = [[float(p.x), float(p.y), float(p.z), float(p.visibility or 0.0)] for p in pose_res.pose_landmarks[0]]
    return {"hands": hands, "pose": pose}


def _as_result(frame: dict):
    """Сырой кадр из эталона -> объект как у MediaPipe, для assign_hands."""
    lms = [[SimpleNamespace(x=p[0], y=p[1], z=p[2]) for p in h["points"]] for h in frame["hands"]]
    hd = [[SimpleNamespace(category_name=h["label"], score=h["score"])] for h in frame["hands"]]
    return SimpleNamespace(hand_landmarks=lms, handedness=hd)


def expected_features(frames: list[dict], aspect: float) -> list[list[float]]:
    lefts, rights, poses = [], [], []
    for f in frames:
        pose = np.array(f["pose"], dtype=np.float64) if f["pose"] is not None else None
        left, right = assign_hands(_as_result(f), pose, aspect=aspect)
        lefts.append(left)
        rights.append(right)
        poses.append(pose[:, :3] if pose is not None else None)
    return normalize_sequence(lefts, rights, poses, aspect=aspect).tolist()


def real_cases(video_dir: Path, n_videos: int, models_dir: Path, max_frames: int) -> list[dict]:
    import cv2
    import mediapipe as mp

    hand_model = ensure_model("hand", models_dir)
    pose_model = ensure_model("pose_full", models_dir)
    cases = []
    for video in sorted(video_dir.glob("*.mp4"))[:n_videos]:
        cap = cv2.VideoCapture(str(video))
        fps = cap.get(cv2.CAP_PROP_FPS) or 30.0
        hand_lm, pose_lm = make_landmarkers(hand_model, pose_model)
        frames, i, w, h = [], 0, 0, 0
        while len(frames) < max_frames:
            ok, img = cap.read()
            if not ok:
                break
            h, w = img.shape[:2]
            image = mp.Image(image_format=mp.ImageFormat.SRGB, data=cv2.cvtColor(img, cv2.COLOR_BGR2RGB))
            ts = int(i * 1000 / fps)
            i += 1
            frames.append(_frame_from_mediapipe(hand_lm.detect_for_video(image, ts), pose_lm.detect_for_video(image, ts)))
        cap.release()
        hand_lm.close()
        pose_lm.close()
        cases.append({"name": f"video {video.stem[:8]}", "aspect": w / h, "frames": frames})
    return cases


def synthetic_cases(base: dict) -> list[dict]:
    """Трудные случаи на основе настоящего кадра с позой и хотя бы одной кистью."""
    def pose_side(f):
        if f["pose"] is None or not f["hands"]:
            return None
        pts = np.array(f["hands"][0]["points"])
        return _side_from_pose(pts, np.array(f["pose"]), base["aspect"])

    # Кадр, где кисть лежит у хорошо видимого запястья позы: тогда поза умеет поправить метку.
    frame = next(f for f in base["frames"] if pose_side(f) is not None)
    hand = frame["hands"][0]
    pose = frame["pose"]
    shifted = {**hand, "points": [[p[0] + 0.2, p[1], p[2]] for p in hand["points"]]}
    duplicate = {**hand, "score": hand["score"] - 0.1, "points": [[p[0] + 0.01, p[1], p[2]] for p in hand["points"]]}
    flipped = {**hand, "label": "Right" if hand["label"] == "Left" else "Left"}
    hidden_wrists = [p[:3] + [0.1] if i in (15, 16) else p for i, p in enumerate(pose)]
    a = base["aspect"]
    return [
        {"name": "нет позы во всём окне", "aspect": a, "frames": [{"hands": [hand], "pose": None}] * 3},
        {"name": "поза только в среднем кадре", "aspect": a,
         "frames": [{"hands": [hand], "pose": None}, {"hands": [hand], "pose": pose}, {"hands": [hand], "pose": None}]},
        {"name": "две кисти с одной меткой", "aspect": a,
         "frames": [{"hands": [hand, {**shifted, "label": hand["label"]}], "pose": hidden_wrists}]},
        {"name": "дубль одной кисти", "aspect": a, "frames": [{"hands": [hand, duplicate], "pose": pose}]},
        {"name": "метка противоположная, решает поза", "aspect": a, "frames": [{"hands": [flipped], "pose": pose}]},
        {"name": "запястья позы не видны, решает метка", "aspect": a, "frames": [{"hands": [flipped], "pose": hidden_wrists}]},
        {"name": "кадр без рук", "aspect": a, "frames": [{"hands": [], "pose": pose}]},
        {"name": "пустой кадр", "aspect": a, "frames": [{"hands": [], "pose": None}]},
    ]


def main(argv=None) -> int:
    for stream in (sys.stdout, sys.stderr):
        if hasattr(stream, "reconfigure"):
            stream.reconfigure(encoding="utf-8", errors="replace")
    parser = argparse.ArgumentParser(description=__doc__.splitlines()[0])
    parser.add_argument("--in", dest="src", type=Path, required=True, help="папка с видео")
    parser.add_argument("--out", type=Path, required=True)
    parser.add_argument("--videos", type=int, default=3)
    parser.add_argument("--frames", type=int, default=40, help="сколько кадров брать из каждого видео")
    parser.add_argument("--models-dir", type=Path, default=Path("ml/data/models"))
    args = parser.parse_args(argv)

    cases = real_cases(args.src, args.videos, args.models_dir, args.frames)
    if not cases:
        print("Нет видео", file=sys.stderr)
        return 1
    cases += synthetic_cases(cases[0])
    for c in cases:
        c["expected"] = expected_features(c["frames"], c["aspect"])
    # Приведение длины: какие кадры берёт resample_nearest (numpy округляет 0.5 к чётному).
    from ml.train.data import resample_nearest
    resample = []
    for n in (1, 2, 3, 4, 7, 10, 31, 32, 33, 47, 64, 100):
        marker = np.arange(n, dtype=np.float32)[:, None]
        resample.append({"n": n, "frames": 32, "index": resample_nearest(marker, 32)[:, 0].astype(int).tolist()})
    args.out.parent.mkdir(parents=True, exist_ok=True)
    args.out.write_text(json.dumps({"format_version": FORMAT_VERSION, "cases": cases, "resample": resample},
                                   ensure_ascii=False), encoding="utf-8")
    print(f"{len(cases)} случаев, {sum(len(c['frames']) for c in cases)} кадров -> {args.out} "
          f"({args.out.stat().st_size // 1024} КБ)")
    return 0


if __name__ == "__main__":
    sys.exit(main())
