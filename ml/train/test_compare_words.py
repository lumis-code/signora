"""Сравнение моделей на одном тесте: сопоставление классов по имени и метрики (без TensorFlow)."""

import numpy as np

import pytest

from ml.train.compare_words import evaluate, model_files, parse_model, project
from ml.train.data import NO_EVENT, Dataset


def test_project_by_class_name_and_missing_class_is_zero():
    probs = np.array([[0.1, 0.2, 0.3, 0.4]])
    out = project(probs, ["нет", "да", "кто", NO_EVENT], ["да", "кто", "рад", NO_EVENT])
    np.testing.assert_allclose(out, [[0.2, 0.3, 0.0, 0.4]])


def test_model_files_for_run_dir_and_recognition_path(tmp_path):
    assert model_files(tmp_path) == (tmp_path / "model.tflite", tmp_path / "labels.json")
    base = tmp_path / "words_v1"
    assert model_files(base) == (tmp_path / "words_v1.tflite", tmp_path / "words_v1.labels.json")


def test_evaluate_counts_own_threshold_and_word_accuracy():
    classes = ["да", "кто", NO_EVENT]
    labels = np.array([0, 0, 1, 2])
    probs = np.array([[0.9, 0.05, 0.05], [0.2, 0.7, 0.1], [0.1, 0.8, 0.1], [0.1, 0.1, 0.8]])
    test = Dataset([np.zeros((2, 204))] * 4, labels, np.array(["u"] * 4), np.zeros(4, bool), list("abcd"), classes)
    r = evaluate(probs, test, own_threshold=0.3, max_false_accept=0.02, max_pair_false_accept=0.6)
    assert r["accuracy"] == 0.75
    assert abs(r["word_accuracy"] - 2 / 3) < 1e-9
    own = r["own_threshold"]
    assert own["threshold"] == 0.3
    assert abs(own["accept"] - 2 / 3) < 1e-9          # «да» с 0.2 не засчитано
    assert own["worst_pair"] == 0.5                    # половина «да» прошла как «кто»
    assert any(row["threshold"] == 0.3 for row in r["verification"])


def test_evaluate_own_threshold_uses_class_thresholds():
    """Как в приложении: у alphabet_v2 порог Щ=0.3, у остальных 0.5."""
    classes = ["Ш", "Щ", NO_EVENT]
    labels = np.array([0, 1, 1, 2])
    probs = np.array([[0.6, 0.4, 0.0], [0.6, 0.4, 0.0], [0.2, 0.8, 0.0], [0.0, 0.0, 1.0]])
    test = Dataset([np.zeros((2, 204))] * 4, labels, np.array(["u"] * 4), np.zeros(4, bool), list("abcd"), classes)
    plain = evaluate(probs, test, 0.5, 0.02, 0.6)["own_threshold"]
    assert abs(plain["accept"] - 2 / 3) < 1e-9 and plain["worst_pair"] == 0.5  # Щ 0.4 не засчитана; Щ->Ш 1 из 2
    r = evaluate(probs, test, 0.5, 0.02, 0.6, {"Щ": 0.3, "Ж": 0.9})["own_threshold"]  # класса нет в тесте — пропуск
    assert r["class_thresholds"] == {"Щ": 0.3, "Ж": 0.9}
    assert r["accept"] == 1.0                                              # обе Щ засчитаны
    assert r["worst_pair"] == 1.0 and r["worst_pair_name"] == "Ш -> Щ"     # но Ш 0.4 проходит как Щ


def test_parse_model_with_and_without_people(tmp_path):
    assert parse_model("b3=ml/runs/b3-best") == ("b3", __import__("pathlib").Path("ml/runs/b3-best"), None)
    name, path, users = parse_model("cv=ml/runs/f0@ml/runs/b9/fold0_users.json")
    assert (name, path.as_posix(), users.as_posix()) == ("cv", "ml/runs/f0", "ml/runs/b9/fold0_users.json")
    for bad in ("ml/runs/x", "=ml/runs/x", "x="):
        with pytest.raises(ValueError):
            parse_model(bad)
