"""Эталон выходов модели для проверки TFLite на iOS.

Берёт признаки из recognition/src/test/resources/parity_v1.json, приводит каждое окно к `frames`
кадрам (nearest, как Sequences.resample) и прогоняет через модель LiteRT (Python).
iOS-тест RecognitionTests сверяет свои вероятности с этим файлом.

Запуск (нужен ai-edge-litert и numpy):
  python3 -I ios/tools/make-model-golden.py <корень репозитория>
"""
import json
import pathlib
import sys

import numpy as np
from ai_edge_litert.interpreter import Interpreter

root = pathlib.Path(sys.argv[1] if len(sys.argv) > 1 else ".")
models = root / "recognition/src/main/assets/models"
labels = json.loads((models / "alphabet_v2.labels.json").read_text(encoding="utf-8"))
parity = json.loads((root / "recognition/src/test/resources/parity_v1.json").read_text(encoding="utf-8"))
frames = labels["frames"]

interp = Interpreter(model_path=str(models / "alphabet_v2.tflite"))
inp = interp.get_input_details()[0]
out = interp.get_output_details()[0]
interp.resize_tensor_input(inp["index"], [1, frames, labels["feature_dim"]])
interp.allocate_tensors()


def nearest(n: int) -> list[int]:
    # как Sequences.nearestIndex: round(linspace(0, n-1, frames)), половинки к чётному (numpy)
    return [int(i) for i in np.round(np.linspace(0, n - 1, frames))]


cases = []
for case in parity["cases"]:
    x = np.asarray(case["expected"], dtype=np.float32)
    window = x[nearest(len(x))]
    interp.set_tensor(inp["index"], window[None, ...])
    interp.invoke()
    probs = interp.get_tensor(out["index"])[0]
    cases.append({"name": case["name"], "probs": [float(p) for p in probs]})

dest = root / "ios/Packages/Recognition/Tests/RecognitionTests/model_golden_alphabet_v2.json"
dest.write_text(json.dumps({"model": "alphabet_v2", "frames": frames, "classes": labels["classes"], "cases": cases},
                           ensure_ascii=False, indent=1) + "\n", encoding="utf-8")
print(f"{dest}: {len(cases)} окон, {len(labels['classes'])} классов")
