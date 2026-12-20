"""Пайплайн Б10 (без TensorFlow: только команды, проверки и вывод). Запуск: python -m pytest ml -q"""

import json
from pathlib import Path

import pytest

from ml.datasets.slovo_words import check_no_users, main as slovo_words_main, pretrain_rows, without_users
from ml.train.pretrain_pipeline import check_pretrain_annotations, main, plan, verdict


def _arg(args: list[str], flag: str) -> str:
    return args[args.index(flag) + 1]


def test_without_users_drops_test_people_from_every_dataset():
    bukva = [{"attachment_id": "b1", "text": "А", "user_id": "t1", "train": "True"},
             {"attachment_id": "b2", "text": "Б", "user_id": "u1", "train": "False"}]
    slovo = [{"attachment_id": "s1", "text": "друг", "user_id": "t2", "train": "True"},
             {"attachment_id": "s2", "text": "друг", "user_id": "u2", "train": "True"}]
    rows = without_users(pretrain_rows(bukva, slovo), ["t1", "t2"])
    assert [r["attachment_id"] for r in rows] == ["b2", "s2"]
    check_no_users(rows, ["t1", "t2"])


def test_check_no_users_finds_leak():
    with pytest.raises(ValueError, match="t1"):
        check_no_users([{"attachment_id": "a", "text": "А", "user_id": "t1"}], ["t1", "t9"])


def test_pretrain_annotations_cli_excludes_users(tmp_path):
    bukva = tmp_path / "bukva.tsv"
    bukva.write_text("attachment_id\tuser_id\ttext\ttrain\nb1\tt1\tА\tFalse\nb2\tu1\tА\tTrue\n", encoding="utf-8")
    slovo = tmp_path / "slovo.csv"
    slovo.write_text("attachment_id\ttext\tuser_id\ttrain\ns1\tдруг\tu2\tFalse\ns2\tno_event\tt1\tTrue\n",
                     encoding="utf-8")
    users = tmp_path / "test_users.json"
    users.write_text(json.dumps(["t1"]), encoding="utf-8")
    out = tmp_path / "pre.tsv"
    assert slovo_words_main(["pretrain-annotations", str(bukva), str(slovo),
                             "--exclude-users", str(users), "--out", str(out)]) == 0
    lines = out.read_text(encoding="utf-8").splitlines()
    assert lines[0] == "attachment_id\ttext\tuser_id\ttrain"
    assert [line.split("\t")[0] for line in lines[1:]] == ["b2", "s1"]
    assert check_pretrain_annotations(out, users) == 2


def test_pipeline_refuses_annotations_with_test_people(tmp_path, capsys):
    ann = tmp_path / "pre.tsv"
    ann.write_text("attachment_id\ttext\tuser_id\ttrain\na\tА\tt1\tTrue\n", encoding="utf-8")
    users = tmp_path / "test_users.json"
    users.write_text(json.dumps(["t1"]), encoding="utf-8")
    assert main(["--pretrain-annotations", str(ann), "--test-users", str(users), "--dry-run"]) == 1
    assert "люди теста" in capsys.readouterr().err


def test_plan_pretrain_then_finetune_each_seed_then_ensemble_and_compare():
    steps = plan(Path("runs/x"), [1, 2], pre_epochs=30, width=128, pre_lr=2e-3)
    assert [s[0] for s in steps] == ["pretrain", "finetune-s1", "finetune-s2", "ensemble", "compare"]
    pre = steps[0][2]
    assert pre[0] == "ml.train.train"
    assert _arg(pre, "--epochs") == "30"
    assert _arg(pre, "--exclude-users").endswith("words_v1_test_users.json")
    assert "--label-map" not in pre and "--test-users" not in pre  # все классы, без деления по словам
    for (_, done, ft), seed in zip(steps[1:3], (1, 2)):
        assert _arg(ft, "--init-from") == str(Path("runs/x-pre") / "model.keras")
        assert _arg(ft, "--seed") == str(seed)
        assert _arg(ft, "--width") == _arg(pre, "--width")  # перенос весов требует ту же ширину
        assert _arg(ft, "--test-users") == _arg(pre, "--exclude-users")
        assert done == Path(f"runs/x-ls-s{seed}") / "model.keras"
    ens = steps[3][2]
    assert ens[ens.index("--runs") + 1:ens.index("--runs") + 3] == [str(Path("runs/x-ls-s1")), str(Path("runs/x-ls-s2"))]
    compare = steps[4][2]
    assert "--model=b8-best=ml/runs/b8-best" in compare
    assert f"--model=x-best={Path('runs/x-best')}" in compare
    assert _arg(compare, "--test-users") == _arg(pre, "--exclude-users")


def test_plan_trial_options():
    steps = plan(Path("runs/t"), [1], pre_epochs=1, width=96, pre_lr=1e-3, limit=50, ft_epochs=2)
    assert _arg(steps[0][2], "--limit") == "50"
    assert _arg(steps[1][2], "--epochs") == "2"
    full = plan(Path("runs/t"), [1], pre_epochs=1, width=96, pre_lr=1e-3)
    assert "--limit" not in full[0][2] and "--epochs" not in full[1][2]


def _model(word_acc, accept, false_accept, worst, threshold=0.5):
    return {"word_accuracy": word_acc, "own_threshold": {"threshold": threshold, "accept": accept,
                                                         "false_accept": false_accept, "worst_pair": worst}}


def test_verdict_needs_better_words_and_accept_and_not_worse_false_accepts():
    base = _model(0.853, 0.745, 0.0047, 0.17)
    better = {"models": {"b8-best": base, "new": _model(0.88, 0.78, 0.0040, 0.17)}}
    ok, lines = verdict(better, "b8-best", "new")
    assert ok and len(lines) == 5
    for worse in (_model(0.853, 0.78, 0.004, 0.1),   # точность слов та же — не лучше
                  _model(0.90, 0.70, 0.004, 0.1),    # своих меньше
                  _model(0.90, 0.80, 0.006, 0.1),    # чужих больше
                  _model(0.90, 0.80, 0.004, 0.25)):  # худшая пара хуже
        ok, lines = verdict({"models": {"b8-best": base, "new": worse}}, "b8-best", "new")
        assert not ok
        assert any("ХУЖЕ" in line for line in lines)


def test_dry_run_prints_commands_and_skips_nothing(tmp_path, capsys):
    ann = tmp_path / "pre.tsv"
    ann.write_text("attachment_id\ttext\tuser_id\ttrain\na\tА\tu1\tTrue\n", encoding="utf-8")
    users = tmp_path / "test_users.json"
    users.write_text(json.dumps(["t1"]), encoding="utf-8")
    assert main(["--pretrain-annotations", str(ann), "--test-users", str(users), "--prefix",
                 str(tmp_path / "b10"), "--dry-run"]) == 0
    out = capsys.readouterr().out
    assert "людей теста нет" in out
    assert out.count("python -m ml.train.train") == 3
