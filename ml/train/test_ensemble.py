"""Ансамбль в одной TFLite и обучение с весами классов / фокальной потерей / своими порогами.

Нужен TensorFlow, без него тесты пропускаются.
"""

import json
from pathlib import Path

import numpy as np
import pytest

tf = pytest.importorskip("tensorflow")

from ml.landmarks.normalize import FEATURE_DIM  # noqa: E402
from ml.train import ensemble, train  # noqa: E402
from ml.train.data import Dataset  # noqa: E402
from ml.train.ensemble import build_ensemble  # noqa: E402
from ml.train.model import build_model  # noqa: E402
from ml.train.test_data import seq  # noqa: E402
from ml.train.train import BatchGenerator, check_tflite, export_tflite, make_loss  # noqa: E402


def _x(n=6, frames=8, seed=0):
    return np.random.default_rng(seed).normal(size=(n, frames, FEATURE_DIM)).astype(np.float32)


def test_build_ensemble_averages_members_and_exports(tmp_path: Path):
    import keras

    keras.utils.set_random_seed(0)
    a = build_model(num_classes=4, frames=8, width=16, arch="v2")
    b = build_model(num_classes=4, frames=8, width=16, arch="v2")
    x = _x()
    model = build_ensemble([a, b])
    probs = model.predict(x, verbose=0)
    expected = (a.predict(x, verbose=0) + b.predict(x, verbose=0)) / 2
    np.testing.assert_allclose(probs, expected, atol=1e-6)
    np.testing.assert_allclose(probs.sum(1), 1, atol=1e-5)

    path = tmp_path / "ens.tflite"
    assert export_tflite(model, path) > 0
    assert check_tflite(path, x, probs) < 1e-4
    model.save(tmp_path / "ens.keras")
    again = keras.models.load_model(tmp_path / "ens.keras")
    np.testing.assert_allclose(again.predict(x, verbose=0), probs, atol=1e-6)


def test_build_ensemble_single_model_is_same_model():
    a = build_model(num_classes=3, frames=8, width=16, arch="v2")
    x = _x()
    np.testing.assert_allclose(build_ensemble([a]).predict(x, verbose=0), a.predict(x, verbose=0), atol=1e-6)


def test_build_ensemble_rejects_mismatch_and_empty():
    with pytest.raises(ValueError):
        build_ensemble([])
    with pytest.raises(ValueError):
        build_ensemble([build_model(num_classes=3, frames=8, width=16), build_model(num_classes=4, frames=8, width=16)])
    with pytest.raises(ValueError):
        build_ensemble([build_model(num_classes=3, frames=8, width=16), build_model(num_classes=3, frames=16, width=16)])


def test_make_loss_variants():
    assert make_loss()[2] is False                       # как раньше: sparse, метки-числа
    assert make_loss(label_smoothing=0.1)[2] is True
    loss, _, one_hot = make_loss(focal_gamma=2.0)
    assert one_hot and loss.gamma == 2.0


def test_batch_generator_one_hot_and_class_weights():
    data = Dataset([seq(10, seed=i) for i in range(5)], np.array([0, 1, 2, 1, 0]), np.array(["u"] * 5),
                   np.ones(5, dtype=bool), [str(i) for i in range(5)], ["А", "Б", "no_event"])
    weights = np.array([1.0, 3.0, 1.0], dtype=np.float32)
    gen = BatchGenerator.create(data, frames=8, batch_size=5, seed=0, one_hot=3, class_weights=weights)
    x, y, w = gen[0]
    assert x.shape == (5, 8, FEATURE_DIM) and y.shape == (5, 3)
    np.testing.assert_allclose(y.sum(1), 1)
    np.testing.assert_allclose(w, weights[y.argmax(1)])  # вес — по классу этого же примера
    x, y = BatchGenerator.create(data, frames=8, batch_size=5, seed=0)[0]
    assert y.shape == (5,)


def _tiny_dataset(root: Path) -> tuple[Path, Path]:
    """3 класса, 8 человек: 6 в обучении (из них часть в валидации), 2 в тесте."""
    npy = root / "npy"
    npy.mkdir()
    rows = ["attachment_id\tuser_id\ttext\ttrain"]
    k = 0
    for user in range(8):
        for text in ("А", "Б", "no_event"):
            for _ in range(2):
                x = seq(12, seed=k)
                x[:, :3] += {"А": 2.0, "Б": -2.0, "no_event": 0.0}[text]
                np.save(npy / f"v{k}.npy", x)
                rows.append(f"v{k}\tu{user}\t{text}\t{user < 6}")
                k += 1
    ann = root / "annotations.tsv"
    ann.write_text("\n".join(rows) + "\n", encoding="utf-8")
    return npy, ann


def test_train_with_weights_focal_thresholds_then_ensemble(tmp_path: Path):
    npy, ann = _tiny_dataset(tmp_path)
    common = ["--landmarks", str(npy), "--annotations", str(ann), "--frames", "8", "--epochs", "1",
              "--width", "16", "--batch-size", "8", "--val-fraction", "0.2", "--split-seed", "0"]
    runs = [tmp_path / "a", tmp_path / "b"]
    assert train.main(common + ["--out", str(runs[0]), "--seed", "1", "--class-weight", "Б=2",
                                "--class-threshold", "Б=0.9"]) == 0
    assert train.main(common + ["--out", str(runs[1]), "--seed", "2", "--focal-gamma", "2",
                                "--auto-class-thresholds", "0.3"]) == 0
    labels = json.loads((runs[0] / "labels.json").read_text(encoding="utf-8"))
    assert labels["class_thresholds"] == {"Б": 0.9} and labels["feature_dim"] == FEATURE_DIM
    metrics = json.loads((runs[0] / "metrics.json").read_text(encoding="utf-8"))
    assert metrics["verification_with_class_thresholds"] is not None

    out = tmp_path / "ens"
    assert ensemble.main(["--runs", *map(str, runs), "--landmarks", str(npy), "--annotations", str(ann),
                          "--out", str(out), "--split-seed", "0", "--val-fraction", "0.2",
                          "--auto-class-thresholds", "0.3"]) == 0
    labels = json.loads((out / "labels.json").read_text(encoding="utf-8"))
    assert labels["ensemble"] == 2 and labels["frames"] == 8 and labels["classes"] == ["А", "Б", "no_event"]
    metrics = json.loads((out / "metrics.json").read_text(encoding="utf-8"))
    assert metrics["tflite_max_abs_diff"] < 1e-4 and metrics["videos"]["test"] == 12


def test_ensemble_refuses_different_classes(tmp_path: Path):
    for name, classes in (("a", ["А", "Б"]), ("b", ["А", "В"])):
        (tmp_path / name).mkdir()
        (tmp_path / name / "labels.json").write_text(json.dumps({"classes": classes, "frames": 8}), encoding="utf-8")
    assert ensemble.main(["--runs", str(tmp_path / "a"), str(tmp_path / "b"), "--landmarks", str(tmp_path),
                          "--annotations", str(tmp_path / "x.tsv"), "--out", str(tmp_path / "o")]) == 1
