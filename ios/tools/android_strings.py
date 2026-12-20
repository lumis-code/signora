#!/usr/bin/env python3
"""Тексты интерфейса iOS из Android: app/src/main/res/values*/strings.xml → Localizable.strings(dict).

Один источник текстов для обоих приложений: правим strings.xml, iOS подхватывает при сборке.
Тексты, которых на Android пока нет (подсказки камеры), лежат в ios/strings/values*/strings.xml в том же
формате и добавляются к строкам Android; при совпадении имени берётся строка Android.
Запуск: android_strings.py <корень репозитория> <папка вывода>
В папке вывода появятся ru.lproj/ и en.lproj/ (Localizable.strings и Plurals.json).
"""
import json
import re
import sys
import xml.etree.ElementTree as ET
from pathlib import Path

LANGS = {"ru": "values", "en": "values-en"}
ARG = re.compile(r"%(\d+\$)?([sdf])")


def android_text(el) -> str:
    text = "".join(el.itertext())
    if len(text) >= 2 and text[0] == '"' and text[-1] == '"':
        text = text[1:-1]
    else:
        text = re.sub(r"\s+", " ", text)  # как Android: пробелы схлопываются вне кавычек
    out, i = [], 0
    while i < len(text):
        c = text[i]
        if c == "\\" and i + 1 < len(text):
            n = text[i + 1]
            out.append({"n": "\n", "t": "\t", "'": "'", '"': '"', "@": "@", "?": "?", "\\": "\\"}.get(n, n))
            i += 2
            continue
        out.append(c)
        i += 1
    return "".join(out)


def ios_format(s: str) -> str:
    # %1$s → %1$@, %s → %@; %d и %1$d остаются (Int в Swift передаём как Int).
    return ARG.sub(lambda m: "%" + (m.group(1) or "") + ("@" if m.group(2) == "s" else ("ld" if m.group(2) == "d" else "f")), s)


def quote(s: str) -> str:
    return '"' + s.replace("\\", "\\\\").replace('"', '\\"').replace("\n", "\\n").replace("\t", "\\t") + '"'


def read_xml(path: Path, lang: str, strings: dict, plurals: dict) -> None:
    """Строки из strings.xml; уже прочитанные имена не перезаписываются (Android главнее)."""
    for el in ET.parse(path).getroot():
        name = el.get("name")
        if (el.get("translatable") == "false" and lang != "ru") or name in strings or name in plurals:
            continue
        if el.tag == "string":
            strings[name] = ios_format(android_text(el))
        elif el.tag == "plurals":
            plurals[name] = {i.get("quantity"): ios_format(android_text(i)) for i in el.findall("item")}


def convert(root: Path, out: Path) -> dict:
    counts = {}
    for lang, folder in LANGS.items():
        strings, plurals = {}, {}
        read_xml(root / "app/src/main/res" / folder / "strings.xml", lang, strings, plurals)
        extra = root / "ios/strings" / folder / "strings.xml"
        if extra.exists():
            read_xml(extra, lang, strings, plurals)
        d = out / f"{lang}.lproj"
        d.mkdir(parents=True, exist_ok=True)
        lines = ["/* Создано ios/tools/android_strings.py из Android strings.xml (и ios/strings). Не править руками. */"]
        lines += [f"{quote(k)} = {quote(v)};" for k, v in strings.items()]
        (d / "Localizable.strings").write_text("\n".join(lines) + "\n", encoding="utf-8")
        # Множественные формы: свой JSON, форму выбирает приложение (L10n.plural) по правилам CLDR,
        # число передаётся отдельно, как quantity в getQuantityString на Android.
        (d / "Plurals.json").write_text(json.dumps(plurals, ensure_ascii=False, indent=1, sort_keys=True), encoding="utf-8")
        counts[lang] = (len(strings), len(plurals))
    return counts


if __name__ == "__main__":
    print(convert(Path(sys.argv[1]), Path(sys.argv[2])))
