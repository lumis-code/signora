"""Генерирует ДЕМО-контент (MOCK DATA) для приложения: курс РЖЯ и уроки дактиля.

Запуск из корня репозитория:  python app/tools/gen_mock_content.py
Результат: app/src/main/assets/mock/ (зона app/, не content/).

Важно:
- Это НЕ эталон жестов. Видео везде "placeholder", описаний формы руки нет:
  их добавит носитель РЖЯ через уроки Акботы в content/lessons/.
- Значения жестов здесь — только буквы русского алфавита (дактиль), без придуманных слов.
- Настоящий урок из content/lessons/ с тем же id автоматически заменяет демо.
- Главы 2–8 — заглушки ("stub": true): приложение показывает их как «Скоро».
- Демо-уроки alphabet-02..09 не входят в курс (список demoLessons), их видно только в Настройках.
"""
import json
import pathlib
import random

ROOT = pathlib.Path(__file__).resolve().parents[2]
OUT = ROOT / "app/src/main/assets/mock"

LETTERS = [
    ("А", "letter_a"), ("Б", "letter_b"), ("В", "letter_v"), ("Г", "letter_g"), ("Д", "letter_d"),
    ("Е", "letter_ye"), ("Ё", "letter_yo"), ("Ж", "letter_zh"), ("З", "letter_z"), ("И", "letter_i"),
    ("Й", "letter_y_short"), ("К", "letter_k"), ("Л", "letter_l"), ("М", "letter_m"), ("Н", "letter_n"),
    ("О", "letter_o"), ("П", "letter_p"), ("Р", "letter_r"), ("С", "letter_s"), ("Т", "letter_t"),
    ("У", "letter_u"), ("Ф", "letter_f"), ("Х", "letter_kh"), ("Ц", "letter_ts"), ("Ч", "letter_ch"),
    ("Ш", "letter_sh"), ("Щ", "letter_shch"), ("Ъ", "letter_hard_sign"), ("Ы", "letter_y"),
    ("Ь", "letter_soft_sign"), ("Э", "letter_e"), ("Ю", "letter_yu"), ("Я", "letter_ya"),
]
SIGN = dict(LETTERS)

# alphabet-01 (буква А) — настоящий урок Акботы в content/lessons/, здесь его нет.
GROUPS = [
    ("alphabet-02", "Буквы Б, В, Г, Д", "БВГД"),
    ("alphabet-03", "Буквы Е, Ё, Ж, З", "ЕЁЖЗ"),
    ("alphabet-04", "Буквы И, Й, К, Л, М", "ИЙКЛМ"),
    ("alphabet-05", "Буквы Н, О, П, Р, С", "НОПРС"),
    ("alphabet-06", "Буквы Т, У, Ф, Х, Ц", "ТУФХЦ"),
    ("alphabet-07", "Буквы Ч, Ш, Щ, Ъ, Ы", "ЧШЩЪЫ"),
    ("alphabet-08", "Буквы Ь, Э, Ю, Я", "ЬЭЮЯ"),
]

NOTE = "ДЕМО: описание формы руки и движения добавит носитель РЖЯ."


def options_for(letter, pool, rng, n=3):
    others = [l for l in pool if l != letter]
    picked = rng.sample(others, min(n - 1, len(others))) + [letter]
    rng.shuffle(picked)
    return picked


def letter_lesson(lesson_id, title, letters):
    rng = random.Random(lesson_id)
    alphabet = [l for l, _ in LETTERS]
    ex = []
    for l in letters:
        ex.append({"type": "watch_learn", "signId": SIGN[l], "video": "placeholder",
                   "meaning": l, "explanation": f"Буква {l} в дактиле. {NOTE}"})
    for l in letters:
        pool = list(letters) if len(letters) >= 3 else alphabet
        ex.append({"type": "recognize", "signId": SIGN[l], "video": "placeholder",
                   "options": options_for(l, pool, rng), "answer": l,
                   "explanation": f"Это буква {l}."})
    for l in letters[:2]:
        opts = options_for(l, list(letters), rng)
        ex.append({"type": "choose_sign", "prompt": l,
                   "options": [{"signId": SIGN[o], "video": "placeholder"} for o in opts],
                   "answer": SIGN[l], "explanation": f"Верный жест — буква {l}."})
    recall = letters[-1]
    ex.append({"type": "recall", "signId": SIGN[recall], "video": "placeholder", "prompt": recall,
               "explanation": f"Сравни свой жест с эталоном буквы {recall}."})
    practice = letters[0]
    ex.append({"type": "practice", "signId": SIGN[practice], "video": "placeholder",
               "hint": f"Покажи букву {practice} перед камерой",
               "explanation": "Проверка камерой пока демонстрационная: засчитывает любой жест."})
    return {"id": lesson_id, "title": title, "language": "rsl", "formatVersion": 2, "mock": True,
            "exercises": ex}


def review_lesson():
    rng = random.Random("alphabet-09")
    alphabet = [l for l, _ in LETTERS]
    ex = []
    for l in rng.sample(alphabet, 6):
        ex.append({"type": "recognize", "signId": SIGN[l], "video": "placeholder",
                   "options": options_for(l, alphabet, rng, 4), "answer": l,
                   "explanation": f"Это буква {l}."})

    def spell(name):
        return [SIGN[c] for c in name]

    ex.append({
        "type": "conversation", "title": "Знакомство: имя дактилем",
        "explanation": "Имена часто показывают дактилем, буква за буквой.",
        "turns": [
            {"speaker": "partner", "signIds": spell("АНЯ"), "video": "placeholder",
             "caption": "Собеседник показывает своё имя дактилем"},
            {"speaker": "learner", "prompt": "Как зовут собеседника?",
             "options": ["ЯНА", "АНЯ", "ОЛЯ"], "answer": "АНЯ"},
            {"speaker": "partner", "signIds": spell("ДИМА"), "video": "placeholder",
             "caption": "Теперь показывает имя друга"},
            {"speaker": "learner", "prompt": "Как зовут друга?",
             "options": ["ДИМА", "ДИНА", "МИЛА"], "answer": "ДИМА"},
        ],
    })
    l = rng.choice(alphabet)
    ex.append({"type": "practice", "signId": SIGN[l], "video": "placeholder",
               "hint": f"Покажи букву {l} перед камерой",
               "explanation": "Проверка камерой пока демонстрационная."})
    return {"id": "alphabet-09", "title": "Повторение: весь алфавит", "language": "rsl",
            "formatVersion": 2, "mock": True, "exercises": ex}


def first_words():
    # Глава 2 «Первые слова»: уровни берём из словаря Акботы (content/vocabulary/first-words.json),
    # чтобы id и названия уровней были в одном месте. Сами слова в курс не копируем.
    vocab = json.loads((ROOT / "content" / "vocabulary" / "first-words.json").read_text(encoding="utf-8"))
    return {"id": "first-words", "title": vocab["title"],
            "description": "Приветствия, да и нет, я и ты, вопросы и знакомство. Открывается после уровня «А, Б, В»",
            "goals": ["COMMUNICATION", "PERSONAL", "WORK", "EDUCATION"], "stub": False,
            "outcomes": ["Узнавать 15 первых слов по жесту", "Соединять жест и слово", "Сказать «Привет, меня зовут…» (значок «Знакомство»)"],
            "lessons": [{"id": l["id"], "title": l["title"]} for l in vocab["levels"]]}


def stub(mid, title, description, goals):
    return {"id": mid, "title": title, "description": description, "goals": goals, "stub": True,
            "outcomes": [], "lessons": []}


# Глава 1 «Алфавит»: 33 буквы дактиля → 11 уровней по 3 буквы, в порядке LETTERS.
LESSON_SIZE = 3


def level_lesson_id(n):
    # Уровень = ОДИН урок на 3 буквы (знакомство, различение, камера, повторение).
    # Уровень 1 сохраняет id alphabet-01: на нём прогресс учеников ещё с первых версий.
    return "alphabet-01" if n == 0 else f"alphabet-level-{n + 1:02d}"


def legacy_letter_lesson_id(char, sign):
    # Раньше (ветка app/letter-lessons) у каждой буквы был свой урок с этим id.
    # Храним его, чтобы старые прохождения засчитывались уровню и XP не начислялся дважды.
    return "alphabet-01" if char == "А" else f"alphabet-{sign}"


def alphabet_levels():
    levels = []
    for n in range(len(LETTERS) // LESSON_SIZE):
        chunk = LETTERS[n * LESSON_SIZE:(n + 1) * LESSON_SIZE]
        chars = [c for c, _ in chunk]
        level = {
            "id": level_lesson_id(n),
            "title": "Буквы " + ", ".join(chars),
            "letters": [{"char": c, "sign": sign, "legacyLesson": legacy_letter_lesson_id(c, sign)} for c, sign in chunk],
        }
        if n == 0:
            level["goal"] = "Узнать буквы А, Б и В в дактиле и показать их перед камерой"
        levels.append(level)
    return levels


def course():
    levels = alphabet_levels()
    assert len(levels) == 11 and all(len(l["letters"]) == 3 for l in levels)
    return {
        "id": "rsl-basics", "language": "rsl", "title": "Русский жестовый язык", "mock": True,
        # Демо-уроки со всеми 6 типами заданий: не входят в курс, доступны из Настроек с пометкой ДЕМО.
        "demoLessons": [lid for lid, _, _ in GROUPS] + ["alphabet-09"],
        "modules": [
            {"id": "alphabet", "title": "Алфавит", "description": "Дактиль: ручная азбука из 33 букв, по 3 буквы в уровне",
             "goals": ["COMMUNICATION", "EDUCATION", "WORK", "PERSONAL"], "stub": False,
             "outcomes": ["Узнавать буквы дактиля", "Показывать буквы перед камерой"],
             "lessons": levels},
            first_words(),
            stub("family", "Люди и семья", "Члены семьи, люди вокруг", ["COMMUNICATION"]),
            stub("numbers", "Числа и время", "Счёт, часы, дни недели", ["WORK", "EDUCATION"]),
            stub("emotions", "Эмоции", "Чувства и настроение", ["COMMUNICATION"]),
            stub("everyday", "Повседневное общение", "Магазин, транспорт, дом", ["WORK"]),
            stub("questions", "Вопросы и ответы", "Кто, что, где, когда", ["EDUCATION"]),
            stub("conversations", "Диалоги из жизни", "Живые разговоры", ["COMMUNICATION", "WORK"]),
        ],
    }


def write(path, data):
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_text(json.dumps(data, ensure_ascii=False, indent=2) + "\n", encoding="utf-8")


if __name__ == "__main__":
    write(OUT / "course-rsl.json", course())
    for lid, title, letters in GROUPS:
        write(OUT / "lessons" / f"{lid}.json", letter_lesson(lid, title, letters))
    write(OUT / "lessons" / "alphabet-09.json", review_lesson())
    print("Готово:", OUT)
