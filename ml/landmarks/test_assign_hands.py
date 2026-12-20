"""Тесты раскладки кистей по рукам человека. Запуск: python -m pytest ml/landmarks -q"""

from types import SimpleNamespace

import numpy as np

from ml.landmarks.extract import assign_hands


def _hand(wrist_x, label, score=0.9, wrist_y=0.5):
    landmarks = [SimpleNamespace(x=wrist_x, y=wrist_y, z=0.0) for _ in range(21)]
    return landmarks, [SimpleNamespace(category_name=label, score=score)]


def _result(*hands):
    return SimpleNamespace(
        hand_landmarks=[h[0] for h in hands],
        handedness=[h[1] for h in hands],
    )


def _pose(left_wrist=(0.7, 0.5), right_wrist=(0.3, 0.5), visibility=0.9):
    """Обычное видео: левое плечо человека правее на картинке."""
    pose = np.zeros((33, 4))
    pose[11] = [0.6, 0.3, 0.0, 1.0]
    pose[12] = [0.4, 0.3, 0.0, 1.0]
    pose[15] = [*left_wrist, 0.0, visibility]
    pose[16] = [*right_wrist, 0.0, visibility]
    return pose


def _wrist_x(points):
    return None if points is None else float(points[0, 0])


def test_labels_are_used_as_is():
    # Обычное видео: правая рука человека слева на картинке, метка "Right".
    left, right = assign_hands(_result(_hand(0.3, "Right"), _hand(0.7, "Left")))
    assert _wrist_x(right) == 0.3 and _wrist_x(left) == 0.7


def test_single_hand():
    left, right = assign_hands(_result(_hand(0.4, "Right")))
    assert left is None and _wrist_x(right) == 0.4


def test_same_label_resolved_by_position():
    for label in ("Left", "Right"):
        left, right = assign_hands(_result(_hand(0.7, label), _hand(0.3, label)))
        assert _wrist_x(right) == 0.3 and _wrist_x(left) == 0.7


def test_duplicate_of_one_hand_is_dropped():
    # Одна и та же кисть найдена дважды: остаётся одна, с большей уверенностью.
    left, right = assign_hands(_result(_hand(0.70, "Left", score=0.8), _hand(0.71, "Right", score=0.95)))
    assert left is None and _wrist_x(right) == 0.71


def test_pose_fixes_wrong_label():
    # MediaPipe назвал кисть "Right", но она лежит на левом запястье позы.
    left, right = assign_hands(_result(_hand(0.7, "Right")), _pose())
    assert _wrist_x(left) == 0.7 and right is None


def test_pose_ignored_when_wrist_not_visible():
    left, right = assign_hands(_result(_hand(0.7, "Right")), _pose(visibility=0.1))
    assert left is None and _wrist_x(right) == 0.7


def test_pose_ignored_when_hand_far_from_wrist():
    # Кисть далеко от обоих запястий позы: верим метке.
    left, right = assign_hands(_result(_hand(0.7, "Right", wrist_y=0.95)), _pose())
    assert left is None and _wrist_x(right) == 0.7


def test_pose_with_two_hands():
    left, right = assign_hands(_result(_hand(0.7, "Right"), _hand(0.3, "Left")), _pose())
    assert _wrist_x(left) == 0.7 and _wrist_x(right) == 0.3


def test_no_hands():
    assert assign_hands(_result()) == (None, None)


def test_returns_arrays():
    left, _ = assign_hands(_result(_hand(0.7, "Left")))
    assert isinstance(left, np.ndarray) and left.shape == (21, 3)


def test_find_videos_keeps_only_listed_ids(tmp_path):
    from ml.landmarks.extract import find_videos

    for rel in ("train/a.mp4", "train/b.mp4", "test/c.MP4", "test/notes.txt"):
        (tmp_path / rel).parent.mkdir(parents=True, exist_ok=True)
        (tmp_path / rel).write_bytes(b"")
    root, videos = find_videos(tmp_path)
    assert root == tmp_path
    assert [v.name for v in videos] == ["c.MP4", "a.mp4", "b.mp4"]
    _, only = find_videos(tmp_path, {"a", "c", "missing"})
    assert [v.name for v in only] == ["c.MP4", "a.mp4"]
    _, none = find_videos(tmp_path, set())
    assert none == []
