"""Скачать из архива Bukva только обрезанные видео и разметку (~3.4 ГБ вместо ~27 ГБ).

Bukva: алфавит РЖЯ, https://github.com/ai-forever/bukva. Лицензия: вариант CC BY-SA 4.0.
Только для прототипа, перед коммерческим использованием проверить лицензию.

Архив zip хранит файлы без сжатия, а сервер отдаёт куски файла по запросу,
поэтому каждое видео можно взять отдельно, не скачивая весь архив.

    python -m ml.datasets.bukva --out ml/data/raw/bukva

Получится:
    ml/data/raw/bukva/annotations.tsv
    ml/data/raw/bukva/trimmed/<attachment_id>.mp4

Уже скачанные файлы пропускаются, поэтому прерванную загрузку можно продолжить.
"""

from __future__ import annotations

import argparse
import sys
import threading
import time
from concurrent.futures import ThreadPoolExecutor, as_completed
from pathlib import Path
from typing import Optional

URL = "https://rndml-team-cv.obs.ru-moscow-1.hc.sbercloud.ru/datasets/bukva/bukva.zip"


_local = threading.local()


def _archive(url: str):
    """Один открытый архив на поток: оглавление читается один раз, а не на каждый файл."""
    from remotezip import RemoteZip

    if getattr(_local, "zip", None) is None:
        _local.zip = RemoteZip(url)
    return _local.zip


def _fetch(member, out: Path, url: str) -> int:
    target = out / member.filename
    if target.exists() and target.stat().st_size == member.file_size:
        return 0
    target.parent.mkdir(parents=True, exist_ok=True)
    tmp = target.with_suffix(target.suffix + ".part")
    try:
        data = _archive(url).read(member.filename)
    except Exception:
        _local.zip = None  # после сбоя сети откроем архив заново
        raise
    tmp.write_bytes(data)
    tmp.replace(target)
    return member.file_size


def main(argv: Optional[list[str]] = None) -> int:
    for stream in (sys.stdout, sys.stderr):
        if hasattr(stream, "reconfigure"):
            stream.reconfigure(encoding="utf-8", errors="replace")

    parser = argparse.ArgumentParser(description="Скачать обрезанные видео Bukva")
    parser.add_argument("--out", type=Path, required=True)
    parser.add_argument("--limit", type=int, default=None, help="только первые N видео (для проверки)")
    parser.add_argument("--workers", type=int, default=8, help="сколько файлов качать одновременно")
    parser.add_argument("--url", default=URL)
    args = parser.parse_args(argv)

    from remotezip import RemoteZip

    with RemoteZip(args.url) as z:
        members = z.infolist()
    annotations = [m for m in members if m.filename == "annotations.tsv"]
    videos = sorted((m for m in members if m.filename.startswith("trimmed/") and m.filename.endswith(".mp4")),
                    key=lambda m: m.filename)
    if args.limit is not None:
        videos = videos[: args.limit]
    todo = annotations + videos
    total = sum(m.file_size for m in todo)
    print(f"Файлов: {len(todo)} ({total / 1e9:.2f} ГБ) -> {args.out}", flush=True)

    done = failed = 0
    loaded = 0
    started = time.time()
    with ThreadPoolExecutor(max_workers=args.workers) as pool:
        futures = {pool.submit(_fetch, m, args.out, args.url): m for m in todo}
        for i, fut in enumerate(as_completed(futures), 1):
            try:
                loaded += fut.result()
                done += 1
            except Exception as exc:  # сеть может моргнуть: файл докачается при следующем запуске
                failed += 1
                print(f"ОШИБКА {futures[fut].filename}: {exc}", file=sys.stderr, flush=True)
            if i % 200 == 0 or i == len(todo):
                speed = loaded / 1e6 / max(time.time() - started, 1e-6)
                print(f"[{i}/{len(todo)}] скачано {loaded / 1e9:.2f} ГБ, {speed:.1f} МБ/с", flush=True)

    print(f"Готово: {done} файлов, ошибок {failed}. Если есть ошибки, запустите ещё раз.")
    return 0 if failed == 0 else 1


if __name__ == "__main__":
    sys.exit(main())
