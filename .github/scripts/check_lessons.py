"""Проверяет уроки в content/lessons по формату content/schema/lesson.schema.json
и что каждый signId есть в content/signs.csv.
Запуск: pip install jsonschema && python .github/scripts/check_lessons.py
"""
import csv
import json
import pathlib
import sys

from jsonschema import Draft202012Validator

root = pathlib.Path(__file__).resolve().parents[2]
schema = json.loads((root / "content/schema/lesson.schema.json").read_text(encoding="utf-8"))
validator = Draft202012Validator(schema)
with open(root / "content/signs.csv", encoding="utf-8") as f:
    known = {(r["signId"], r["language"]) for r in csv.DictReader(f)}

errors = []
for path in sorted((root / "content/lessons").glob("*.json")):
    name = path.relative_to(root)
    try:
        lesson = json.loads(path.read_text(encoding="utf-8"))
    except json.JSONDecodeError as e:
        errors.append(f"{name}: не JSON: {e}")
        continue
    for e in validator.iter_errors(lesson):
        errors.append(f"{name}: {'/'.join(map(str, e.path)) or '(корень)'}: {e.message}")
    if isinstance(lesson, dict):
        if lesson.get("id") != path.stem:
            errors.append(f"{name}: id '{lesson.get('id')}' не совпадает с именем файла")
        for i, ex in enumerate(lesson.get("exercises", [])):
            sid = ex.get("signId") if isinstance(ex, dict) else None
            if sid and (sid, lesson.get("language")) not in known:
                errors.append(f"{name}: упражнение {i}: signId '{sid}' нет в content/signs.csv для языка {lesson.get('language')}")

if errors:
    print("Найдены ошибки в уроках:")
    print("\n".join(errors))
    sys.exit(1)
print("Уроки в порядке.")
