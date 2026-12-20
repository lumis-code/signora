"""Сравнение моделей на одном тесте: сопоставление классов по имени и метрики (без TensorFlow)."""

import numpy as np

from ml.train.compare_words import evaluate, model_files, project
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
