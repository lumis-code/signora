"""Тест-вектор паритета для модели слов words_v1 (как parity_v1.json для букв).

Записей слов (Slovo) на этом компьютере нет, поэтому окна собраны из настоящих кадров MediaPipe
из parity_v1.json (кисти и поза человека из Bukva), которые двигаются, как в жестах-словах: две руки,
движение по кругу и вверх-вниз, кисть у края кадра, руки пропадают на время. Это не запись жеста,
а проверка, что iOS считает то же, что Python, на окнах «как у слов».

Для каждого окна Python считает:
  expected        признаки v1 (ml/landmarks/normalize.py) — Swift сверяет на Linux (RecognitionCoreTests);
  probs, mirrored вероятности words_v1 для окна, приведённого к 32 кадрам, и для его зеркала (левша) —
                  симулятор iOS сверяет с TFLite (RecognitionTests);
  target, passed  ответ распознавателя: класс-цель (самый вероятный, кроме no_event) и засчитан ли он
                  с порогом класса из labels.json (class_thresholds или общий threshold).

Запуск из корня репозитория (нужны numpy, tensorflow, mediapipe из ml/requirements.txt):
  ml/.venv/Scripts/python.exe ios/tools/make-words-parity.py .
"""
import json
import pathlib
import sys

import numpy as np

root = pathlib.Path(sys.argv[1] if len(sys.argv) > 1 else ".").resolve()
sys.path.insert(0, str(root))

import tensorflow as tf  # noqa: E402

from ml.landmarks.make_parity_fixture import expected_features  # noqa: E402
from ml.train.data import mirror, resample_nearest  # noqa: E402

MODEL = "words_v1"
models = root / "recognition/src/main/assets/models"
labels = json.loads((models / f"{MODEL}.labels.json").read_text(encoding="utf-8"))
parity = json.loads((root / "recognition/src/test/resources/parity_v1.json").read_text(encoding="utf-8"))
frames = labels["frames"]

interp = tf.lite.Interpreter(model_path=str(models / f"{MODEL}.tflite"))
inp = interp.get_input_details()[0]
out = interp.get_output_details()[0]
interp.resize_tensor_input(inp["index"], [1, frames, labels["feature_dim"]])
interp.allocate_tensors()


def predict(window: np.ndarray) -> list[float]:
    interp.set_tensor(inp["index"], window[None, ...].astype(np.float32))
    interp.invoke()
    return [float(p) for p in interp.get_tensor(out["index"])[0]]


def threshold_for(name: str) -> float:
    return float(labels.get("class_thresholds", {}).get(name, labels["threshold"]))


def moved(hand: dict, dx: float, dy: float, label: str | None = None) -> dict:
    return {**hand, "label": label or hand["label"], "points": [[round(p[0] + dx, 6), round(p[1] + dy, 6), p[2]] for p in hand["points"]]}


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


cases = [
    motion("одна рука, круг", 24, lambda u: 0.06 * np.cos(2 * np.pi * u), lambda u: 0.06 * np.sin(2 * np.pi * u)),
    motion("одна рука, вверх-вниз", 20, lambda u: 0.0, lambda u: 0.1 * np.sin(4 * np.pi * u)),
    motion("две руки навстречу", 24, lambda u: -0.12 * u, lambda u: 0.0, two_hands=True),
    motion("две руки, круг", 28, lambda u: 0.05 * np.cos(2 * np.pi * u), lambda u: 0.05 * np.sin(2 * np.pi * u), two_hands=True),
    motion("рука пропадает в середине", 24, lambda u: 0.08 * u, lambda u: -0.05 * u, gap=range(8, 16)),
    motion("кисть уходит за край кадра", 16, lambda u: 0.5 * u, lambda u: 0.0),
    motion("без позы, рука вниз", 16, lambda u: 0.0, lambda u: 0.15 * u, with_pose=False),
    {"name": "настоящее видео букв", "aspect": aspect, "frames": base["frames"][:32]},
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

dest = root / "recognition/src/test/resources/parity_words_v1.json"
dest.write_text(json.dumps({"format_version": parity["format_version"], "model": MODEL, "frames": frames,
                            "classes": classes, "cases": cases}, ensure_ascii=False) + "\n", encoding="utf-8")
for c in cases:
    print(f"{c['name']}: цель «{c['target']}», засчитано {c['passed']}, "
          f"max p={max(max(c['probs']), max(c['mirrored'])):.3f}")
print(f"{dest}: {len(cases)} окон, {sum(len(c['frames']) for c in cases)} кадров ({dest.stat().st_size // 1024} КБ)")
