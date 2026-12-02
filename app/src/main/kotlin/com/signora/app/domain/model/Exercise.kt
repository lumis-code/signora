package com.signora.app.domain.model

/**
 * Задание урока. Новый тип = новый подкласс здесь, ветка в парсере,
 * проверка в [com.signora.app.domain.session.Grader] и экран в ui/lesson/exercise.
 * Движок урока (LessonSession) при этом не меняется.
 */
sealed interface Exercise {
    /** Ключ типа, как в JSON урока. */
    val type: String
    /** Какие жесты тренирует задание (для журнала попыток и повторения). */
    val signIds: List<String>
    /**
     * Что проверяет задание: жесты или слова словаря (для итога урока и повтора ошибок).
     * У текстовых заданий жестов нет: [signIds] пуст, а здесь — id слов.
     */
    val itemIds: List<String> get() = signIds
    /** Объяснение после ответа. Пишет автор урока. */
    val explanation: String?
    /** Нужно ли ответить, или задание просто показывает материал. */
    val graded: Boolean get() = true

    /** Посмотри жест и запомни. Не проверяется. */
    data class WatchLearn(
        val signId: String,
        val video: String,
        val meaning: String,
        override val explanation: String?,
    ) : Exercise {
        override val type = "watch_learn"
        override val signIds = listOf(signId)
        override val graded = false
    }

    /** Видео жеста → выбери значение. (Старый тип watch_and_pick.) */
    data class Recognize(
        val signId: String,
        val video: String,
        val options: List<String>,
        val answer: String,
        override val explanation: String?,
        /** id слова словаря (глава из слов); null — [signId]. */
        val itemId: String? = null,
    ) : Exercise {
        override val type = "recognize"
        override val signIds = listOf(signId)
        override val itemIds get() = listOf(itemId ?: signId)
    }

    /** Значение → выбери верный жест из нескольких видео. */
    data class ChooseSign(
        val prompt: String,
        val options: List<SignOption>,
        val answerSignId: String,
        override val explanation: String?,
        /** id слова словаря (глава из слов); null — [answerSignId]. */
        val itemId: String? = null,
    ) : Exercise {
        override val type = "choose_sign"
        override val signIds = listOf(answerSignId)
        override val itemIds get() = listOf(itemId ?: answerSignId)
    }

    /**
     * «Соедини пары»: видео слева, слова справа ([words] — порядок правой колонки).
     * Верно — все пары собраны без единой ошибки. Создаётся приложением из словаря.
     */
    data class MatchPairs(
        val pairs: List<MatchPair>,
        val words: List<String>,
        override val explanation: String? = null,
    ) : Exercise {
        override val type = "match_pairs"
        override val signIds = pairs.map { it.signId }
        override val itemIds = pairs.map { it.itemId }
    }

    /** «Верно или нет»: видео жеста и слово рядом — это оно? Создаётся приложением из словаря. */
    data class TrueFalse(
        val itemId: String,
        val signId: String,
        val video: String,
        /** Слово на видео. */
        val answer: String,
        /** Слово, которое показываем рядом с видео. */
        val shown: String,
        /** Другие слова, которые можно показать при повторе. */
        val alternatives: List<String>,
        override val explanation: String? = null,
    ) : Exercise {
        override val type = "true_false"
        override val signIds = listOf(signId)
        override val itemIds = listOf(itemId)
        val isMatch: Boolean get() = shown == answer
    }

    /** «Быстрый раунд»: несколько видео подряд, на каждое — слово из двух. Создаётся приложением. */
    data class QuickRound(
        val items: List<QuickItem>,
        override val explanation: String? = null,
    ) : Exercise {
        override val type = "quick_round"
        override val signIds = items.map { it.signId }
        override val itemIds = items.map { it.itemId }
    }

    /** Значение → покажи жест по памяти → сравни с эталоном и оцени себя. */
    data class Recall(
        val signId: String,
        val video: String,
        val prompt: String,
        override val explanation: String?,
    ) : Exercise {
        override val type = "recall"
        override val signIds = listOf(signId)
    }

    /** Повтори жест перед камерой. Проверяет SignCheck. (Старый тип repeat_on_camera.) */
    data class Practice(
        val signId: String,
        val video: String,
        val hint: String?,
        override val explanation: String?,
        /** Что показать крупно (буква уровня или слово). null — как в обычном уроке. */
        val target: String? = null,
        /**
         * Можно ли без ИИ засчитать «Я потренировался». У букв — да (есть эталон урока);
         * у слов — нет: без видео-эталона и проверки ИИ засчитывать нечего, экран честно пишет,
         * что проверка недоступна, и задание просто пропускается (без XP).
         */
        val selfPractice: Boolean = true,
        /** Цель — слово (а не буква): другая подпись на экране. */
        val word: Boolean = false,
        /** id для итога по словам (id слова); null — [signId]. */
        val itemId: String? = null,
    ) : Exercise {
        override val type = "practice"
        override val signIds = listOf(signId)
        override val itemIds get() = listOf(itemId ?: signId)
    }

    /** Диалог: реплики собеседника и ходы ученика. */
    data class Conversation(
        val title: String,
        val turns: List<ConversationTurn>,
        override val explanation: String?,
    ) : Exercise {
        override val type = "conversation"
        override val signIds = turns.flatMap {
            when (it) {
                is ConversationTurn.Partner -> it.signIds
                is ConversationTurn.LearnerChoice -> emptyList()
            }
        }.distinct()
    }

    /**
     * Этап 1 урока уровня: знакомство со всеми буквами уровня по очереди (листаются вперёд и назад).
     * Не проверяется. Создаётся приложением (LevelLessonBuilder), в JSON урока такого типа нет.
     */
    data class LetterIntro(val cards: List<IntroCard>) : Exercise {
        override val type = "letter_intro"
        override val signIds = cards.filter { it.available }.map { it.signId }
        override val explanation: String? = null
        override val graded = false
    }

    /**
     * Глава из слов, «Новый жест»: слово крупно и место для видео жеста. Не проверяется.
     * Жест не выдумываем: пока видео нет, место для него пустое.
     */
    data class WordIntro(val card: WordCard) : Exercise {
        override val type = "word_intro"
        override val signIds = emptyList<String>()
        override val itemIds = listOf(card.id)
        override val explanation: String? = null
        override val graded = false
    }

    /**
     * Буква без учебного материала: честно говорим, что материал готовится,
     * и не просим показать неизвестный жест. Не проверяется, XP не даёт.
     */
    data class MaterialPending(val char: String, val signId: String) : Exercise {
        override val type = "material_pending"
        override val signIds = emptyList<String>()
        override val explanation: String? = null
        override val graded = false
    }
}

/**
 * Карточка знакомства с буквой. [available] — букву можно учить (есть урок или её проверяет ИИ);
 * [video] и [explanation] — только из настоящего урока (null — видео ещё не загружено).
 */
data class IntroCard(
    val char: String,
    val signId: String,
    val available: Boolean,
    val video: String?,
    val explanation: String?,
)

data class SignOption(val signId: String, val video: String)

/** Пара для «Соедини пары»: видео жеста и слово. */
data class MatchPair(val itemId: String, val signId: String, val word: String, val video: String)

/** Один вопрос «Быстрого раунда». */
data class QuickItem(val itemId: String, val signId: String, val video: String, val options: List<String>, val answer: String)

sealed interface ConversationTurn {
    /** Собеседник показывает жест(ы). */
    data class Partner(val signIds: List<String>, val video: String, val caption: String) : ConversationTurn

    /** Ученик выбирает ответ. */
    data class LearnerChoice(val prompt: String, val options: List<String>, val answer: String) : ConversationTurn
}
