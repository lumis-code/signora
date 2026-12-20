"""Тест-вектор паритета для модели слов words_v3 (как parity_v1.json для букв).

Окна двух видов:
  - настоящие видео Slovo людей из теста Б8 (ml/runs/b8/words_v1_test_users.json, их не видела модель):
    сырые точки MediaPipe каждого кадра, как их получит телефон. Признаки сверяются с .npy из
    ml/data/landmarks/slovo (тот же extract.py, что дал данные для обучения);
  - трудные окна из настоящего кадра Bukva (parity_v1.json): две руки, движение, кисть у края кадра,
    руки пропадают, нет позы. Это не жесты, а проверка, что iOS считает то же, что Python.

Для каждого окна Python считает:
  expected        признаки v1 (ml/landmarks/normalize.py) — Swift сверяет на Linux (RecognitionCoreTests);
  probs, mirrored вероятности words_v3 для окна, приведённого к 32 кадрам, и для его зеркала (левша) —
                  симулятор iOS сверяет с TFLite (RecognitionTests);
  target, passed  ответ распознавателя: класс-цель (самый вероятный, кроме no_event) и засчитан ли он
                  с порогом класса из labels.json (class_thresholds или общий threshold).

Запуск из корня репозитория (нужны numpy, tensorflow, mediapipe, opencv из ml/requirements.txt,
видео ml/data/raw/slovo и точки ml/data/landmarks/slovo из Б8, см. ml/README.md):
  ml/.venv/Scripts/python.exe ios/tools/make-words-parity.py .
"""
import csv
import json
import pathlib
import sys

import numpy as np

root = pathlib.Path(sys.argv[1] if len(sys.argv) > 1 else ".").resolve()
sys.path.insert(0, str(root))

import cv2  # noqa: E402
import mediapipe as mp  # noqa: E402
import tensorflow as tf  # noqa: E402

from ml.landmarks.extract import ensure_model, make_landmarkers  # noqa: E402
from ml.landmarks.make_parity_fixture import _frame_from_mediapipe, expected_features  # noqa: E402
from ml.train.data import mirror, resample_nearest  # noqa: E402

MODEL = "words_v3"
# Настоящие видео: слова из разных частей тела и движения + пустой ролик. Самое короткое видео
# каждого слова у тестовых людей, чтобы файл был небольшим.
REAL_WORDS = ["привет", "да", "ты", "что", "no_event"]
MAX_FRAMES = 48
DIGITS = 5  # точки MediaPipe округляем; признаки считаются уже из округлённых точек

models = root / "recognition/src/main/assets/models"
labels = json.loads((models / f"{MODEL}.labels.json").read_text(encoding="utf-8"))
parity = json.loads((root / "recognition/src/test/resources/parity_v1.json").read_text(encoding="utf-8"))
frames = labels["frames"]

interp = tf.lite.Interpreter(model_path=str(models / f"{MODEL}.tflite"))
inp = interp.get_input_details()[0]
out = interp.get_output_details()[0]
assert list(inp["shape"]) == [1, frames, labels["feature_dim"]], inp["shape"]
assert list(out["shape"]) == [1, len(labels["classes"])], out["shape"]
interp.allocate_tensors()


def predict(window: np.ndarray) -> list[float]:
    interp.set_tensor(inp["index"], window[None, ...].astype(np.float32))
    interp.invoke()
    return [float(p) for p in interp.get_tensor(out["index"])[0]]


def threshold_for(name: str) -> float:
    return float(labels.get("class_thresholds", {}).get(name, labels["threshold"]))


def rounded(frame: dict) -> dict:
    hands = [{**h, "points": [[round(v, DIGITS) for v in p] for p in h["points"]]} for h in frame["hands"]]
    pose = None if frame["pose"] is None else [[round(v, DIGITS) for v in p] for p in frame["pose"]]
    return {"hands": hands, "pose": pose}


def slovo_cases() -> list[dict]:
    slovo_labels = {r["slovo_label"]: r["word"] for r in csv.DictReader(open(root / "ml/datasets/slovo_words.csv", encoding="utf-8"))}
    test_users = set(json.loads((root / "ml/runs/b8/words_v1_test_users.json").read_text(encoding="utf-8")))
    landmarks = root / "ml/data/landmarks/slovo"
    best: dict[str, tuple[float, str, pathlib.Path]] = {}
    with open(root / "ml/data/raw/slovo/annotations.csv", encoding="utf-8") as f:
        for r in csv.DictReader(f, delimiter="\t"):
            word = slovo_labels.get(r["text"])
            if word not in REAL_WORDS or r["user_id"] not in test_users:
                continue
            split = "train" if r["train"] == "True" else "test"
            npy = landmarks / split / f"{r['attachment_id']}.npy"
            length = float(r["length"])
            if npy.exists() and length <= MAX_FRAMES and (word not in best or length < best[word][0]):
                best[word] = (length, r["attachment_id"], npy)
    missing = [w for w in REAL_WORDS if w not in best]
    assert not missing, f"нет видео тестовых людей: {missing}"

    hand_model = ensure_model("hand", root / "ml/data/models")
    pose_model = ensure_model("pose_full", root / "ml/data/models")
    cases = []
    for word in REAL_WORDS:
        _, video_id, npy = best[word]
        video = root / "ml/data/raw/slovo" / npy.parent.name / f"{video_id}.mp4"
        cap = cv2.VideoCapture(str(video))
        fps = cap.get(cv2.CAP_PROP_FPS) or 30.0
        hand_lm, pose_lm = make_landmarkers(hand_model, pose_model)
        seq, i, w, h, last_ts = [], 0, 0, 0, -1
        while True:
            ok, img = cap.read()
            if not ok:
                break
            h, w = img.shape[:2]
            image = mp.Image(image_format=mp.ImageFormat.SRGB, data=cv2.cvtColor(img, cv2.COLOR_BGR2RGB))
            ts = max(int(round(i * 1000.0 / fps)), last_ts + 1)  # время кадра как в extract.py
            last_ts = ts
            i += 1
            seq.append(_frame_from_mediapipe(hand_lm.detect_for_video(image, ts), pose_lm.detect_for_video(image, ts)))
        cap.release()
        hand_lm.close()
        pose_lm.close()
        # Те же точки, что у обучения: признаки из сырых кадров совпадают с .npy из extract.py.
        stored = np.load(npy)
        got = np.asarray(expected_features(seq, w / h), dtype=np.float32)
        assert got.shape == stored.shape and np.abs(got - stored).max() < 1e-4, (video_id, got.shape, stored.shape)
        cases.append({"name": f"Slovo «{word}» {video_id[:8]}", "aspect": w / h, "frames": [rounded(f) for f in seq]})
    return cases


def moved(hand: dict, dx: float, dy: float) -> dict:
    return {**hand, "points": [[round(p[0] + dx, 6), round(p[1] + dy, 6), p[2]] for p in hand["points"]]}


def mirrored_hand(hand: dict) -> dict:
    """Вторая рука: та же кисть, отражённая по горизонтали, с другой меткой."""
    return {**hand, "label": "Right" if hand["label"] == "Left" else "Left",
            "points": [[round(1.0 - p[0], 6), p[1], p[2]] for p in hand["points"]]}


# Настоящий кадр с позой и кистью (первое видео эталона букв).
base = parity["cases"][0]
aspect = base["aspect"]
frame = next(f for f in base["frames"] if f["pose"] is not None and f["hands"])
hand, pose = frame["hands"][0], frame["pose"]
other = mirrored_hand(hand)


def motion(name: str, n: int, dx, dy, two_hands: bool = False, gap: range | None = None, with_pose: bool = True) -> dict:
    seq = []
    for t in range(n):
        u = t / max(n - 1, 1)
        hands = [moved(hand, dx(u), dy(u))]
        if two_hands:
            hands.append(moved(other, -dx(u), dy(u)))
        if gap is not None and t in gap:
            hands = []
        seq.append({"hands": hands, "pose": pose if with_pose else None})
    return {"name": name, "aspect": aspect, "frames": seq}


cases = slovo_cases() + [
    motion("две руки, круг", 28, lambda u: 0.05 * np.cos(2 * np.pi * u), lambda u: 0.05 * np.sin(2 * np.pi * u), two_hands=True),
    motion("рука пропадает в середине", 24, lambda u: 0.08 * u, lambda u: -0.05 * u, gap=range(8, 16)),
    motion("кисть уходит за край кадра", 16, lambda u: 0.5 * u, lambda u: 0.0),
    motion("без позы, рука вниз", 16, lambda u: 0.0, lambda u: 0.15 * u, with_pose=False),
]

classes = labels["classes"]
no_event = labels.get("no_event")
for c in cases:
    # 6 знаков после запятой: Swift сверяет с точностью 1e-4, а файл в 3 раза меньше.
    c["expected"] = [[round(v, 6) for v in row] for row in expected_features(c["frames"], c["aspect"])]
    window = resample_nearest(np.asarray(c["expected"], dtype=np.float32), frames)
    probs = predict(window)
    mirrored = predict(mirror(window))
    order = sorted(range(len(classes)), key=lambda i: -max(probs[i], mirrored[i]))
    target = next(i for i in order if classes[i] != no_event)
    score = max(probs[target], mirrored[target])
    c["probs"], c["mirrored"] = probs, mirrored
    c["target"] = classes[target]
    c["passed"] = bool(score >= threshold_for(classes[target]))

dest = root / "recognition/src/test/resources/parity_words_v3.json"
dest.write_text(json.dumps({"format_version": parity["format_version"], "model": MODEL, "frames": frames,
                            "classes": classes, "cases": cases}, ensure_ascii=False) + "\n", encoding="utf-8")
for c in cases:
    print(f"{c['name']}: цель «{c['target']}», засчитано {c['passed']}, "
          f"max p={max(max(c['probs']), max(c['mirrored'])):.3f}")
print(f"{dest}: {len(cases)} окон, {sum(len(c['frames']) for c in cases)} кадров ({dest.stat().st_size // 1024} КБ)")
