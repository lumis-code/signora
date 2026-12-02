package com.signora.app.domain.plan

import com.signora.app.domain.model.Course

/**
 * Когда открывается глава 2 «Первые слова» и как ученика туда зовут.
 * ТЗ: «ТЗ: глава 2 «Первые слова»», разделы 1 и 7. Чистый Kotlin, покрыт тестами.
 *
 * - Глава 2 закрыта, пока не пройден уровень 1 алфавита («А, Б, В»).
 * - Внутри главы 2 уровни открываются по очереди: следующий — после предыдущего.
 * - Глава 1 не меняется.
 * - «Продолжить» чередует главы: следующей идёт та, где пройдено меньше уровней (при равенстве — алфавит).
 */
object ChapterGate {
    const val ALPHABET_MODULE = "alphabet"
    const val WORDS_MODULE = "first-words"
    /** Уровень, после которого открывается глава 2. */
    const val GATE_LEVEL = "alphabet-01"
    const val WORDS_FIRST_LEVEL = "words-01"
    const val WORDS_FINAL_LEVEL = "words-06"
    /** Множитель XP за первое прохождение первого уровня главы 2. */
    const val FIRST_WORDS_XP_MULTIPLIER = 2

    /** Закрытые уровни главы 2 по прогрессу [completed]. */
    fun locked(course: Course, completed: Set<String>): Set<String> {
        val words = course.modules.firstOrNull { it.id == WORDS_MODULE }?.lessons.orEmpty().map { it.id }
        if (words.isEmpty()) return emptySet()
        if (GATE_LEVEL !in completed) return words.toSet()
        return words.filterIndexed { i, id -> i > 0 && words[i - 1] !in completed && id !in completed }.toSet()
    }

    /** Глава 2 только что открылась: уровень 1 алфавита пройден, а первый уровень слов — нет. */
    fun justUnlocked(completed: Set<String>): Boolean = GATE_LEVEL in completed && WORDS_FIRST_LEVEL !in completed

    /** Во сколько раз умножить XP первого прохождения урока [lessonId]. */
    fun xpMultiplier(lessonId: String): Int = if (lessonId == WORDS_FIRST_LEVEL) FIRST_WORDS_XP_MULTIPLIER else 1

    /**
     * Следующий уровень с чередованием глав 1 и 2. [next] — то, что выбрал план по порядку курса.
     * Если он из глав 1 или 2 и в обеих есть что проходить — берём главу, где пройдено меньше.
     */
    fun interleave(course: Course, available: Set<String>, completed: Set<String>, next: String?): String? {
        val alphabet = course.modules.firstOrNull { it.id == ALPHABET_MODULE }?.lessons.orEmpty().map { it.id }
        val words = course.modules.firstOrNull { it.id == WORDS_MODULE }?.lessons.orEmpty().map { it.id }
        if (next != null && next !in alphabet && next !in words) return next
        val nextAlphabet = alphabet.firstOrNull { it in available && it !in completed }
        val nextWords = words.firstOrNull { it in available && it !in completed }
        if (nextAlphabet == null || nextWords == null) return next ?: nextAlphabet ?: nextWords
        val doneAlphabet = alphabet.count { it in completed }
        val doneWords = words.count { it in completed }
        return if (doneWords < doneAlphabet) nextWords else nextAlphabet
    }
}
