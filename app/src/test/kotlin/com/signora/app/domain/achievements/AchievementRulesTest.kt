package com.signora.app.domain.achievements

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneId

class AchievementRulesTest {
    private val zone = ZoneId.of("Asia/Almaty")
    private val day0 = LocalDate.of(2026, 11, 1)

    /**
     * Модель курса для тестов: уровень 1 настоящий, но с материалом только для «А» (как сейчас);
     * уровни 2 и 3 — «будущие» настоящие уроки с тремя готовыми буквами каждый.
     */
    private val real = setOf("alphabet-01", "alphabet-lesson-02", "alphabet-lesson-03")
    private val verified = mapOf(
        "alphabet-01" to setOf("А"),
        "alphabet-lesson-02" to setOf("Г", "Д", "Е"),
        "alphabet-lesson-03" to setOf("Ё", "Ж", "З"),
    )

    private fun at(d: LocalDate, hour: Int = 12) = d.atTime(hour, 0).atZone(zone).toInstant().toEpochMilli()
    private fun run(id: String, d: LocalDate, xp: Int = 30, correct: Int = 1, graded: Int = 1, hour: Int = 12, minutes: Int = 1) =
        RunRecord(id, "rsl", at(d, hour) - minutes * 60_000L, at(d, hour), xp, correct, graded)

    private fun stats(runs: List<RunRecord>, frozen: Set<LocalDate> = emptySet(), goal: Int = 10) =
        AchievementRules.stats(runs, frozen, real, verified, 33, goal, zone)

    private fun unlocked(runs: List<RunRecord>, frozen: Set<LocalDate> = emptySet(), already: Set<String> = emptySet(), goal: Int = 10) =
        AchievementRules.newlyUnlocked(stats(runs, frozen, goal), already).map { it.id }.toSet()

    @Test
    fun `каталог - 20 достижений (+ «Знакомство»), id и награды не менялись`() {
        val all = AchievementCatalog.all
        assertEquals(20, all.size)
        assertEquals(all.size, all.map { it.id }.toSet().size)
        assertEquals(2250, all.sumOf { it.reward })
        assertEquals(100, AchievementCatalog.byId("first_words_intro")!!.reward)
        assertEquals(25, AchievementCatalog.byId("first_steps")!!.reward)
        assertEquals(300, AchievementCatalog.byId("xp_5000")!!.reward)
    }

    @Test
    fun `значок «Знакомство» - за последний уровень главы 2`() {
        val before = listOf(run("alphabet-01", day0), run("words-01", day0, hour = 13), run("words-05", day0, hour = 14))
        assertFalse("first_words_intro" in unlocked(before))
        assertTrue("first_words_intro" in unlocked(before + run("words-06", day0, hour = 15)))
        assertFalse("first_words_intro" in unlocked(before + run("words-06", day0, hour = 15), already = setOf("first_words_intro")))
    }

    @Test
    fun `ничего не сделано - ничего не открыто`() {
        assertTrue(unlocked(emptyList()).isEmpty())
    }

    @Test
    fun `первый урок открывает только «Первые шаги»`() {
        // Одно проверенное задание — не мастерство; дневная цель 10 минут не выполнена.
        assertEquals(setOf("first_steps"), unlocked(listOf(run("alphabet-01", day0))))
    }

    @Test
    fun `повторы одного урока не дают учебных достижений`() {
        val runs = List(60) { run("alphabet-01", day0.plusDays(it / 10L), hour = 8 + it % 10, correct = 3, graded = 3) }
        val s = stats(runs)
        assertEquals(1, s.lessonsCompleted)
        assertEquals(1, s.lettersLearned)
        assertEquals(1, s.perfectLessons)
        val got = unlocked(runs)
        listOf("getting_started", "dedicated_learner", "knowledge_seeker", "learning_enthusiast", "first_five", "sharp_memory", "consistent_practice")
            .forEach { assertFalse(it, it in got) }
    }

    @Test
    fun `уроки - разные настоящие уроки, демо и повтор ошибок не считаются`() {
        val runs = listOf(
            run("alphabet-01", day0), run("alphabet-lesson-02", day0), run("alphabet-lesson-03", day0),
            run("alphabet-02", day0), // демо-урок
            run("alphabet-01~review", day0),
        )
        assertEquals(3, stats(runs).lessonsCompleted)
    }

    @Test
    fun `буквы - только с настоящим материалом, заглушки не считаются`() {
        // Уровень 1 пройден: выучена только «А», хотя в уровне три буквы.
        assertEquals(1, stats(listOf(run("alphabet-01", day0))).lettersLearned)
        val three = listOf(run("alphabet-01", day0), run("alphabet-lesson-02", day0))
        assertEquals(4, stats(three).lettersLearned)
        assertFalse("first_five" in unlocked(three))
        assertTrue("first_five" in unlocked(three + run("alphabet-lesson-03", day0)))
    }

    @Test
    fun `урок без файла (заглушка) не учит буквы`() {
        // alphabet-lesson-11 не входит в настоящие уроки: даже запись в журнале ничего не даёт.
        assertEquals(0, stats(listOf(run("alphabet-lesson-11", day0))).lettersLearned)
        assertEquals(0, stats(listOf(run("alphabet-lesson-11", day0))).lessonsCompleted)
    }

    @Test
    fun `алфавит - цель 33 буквы, сейчас прогресс 1`() {
        val s = stats(listOf(run("alphabet-01", day0)))
        val def = AchievementCatalog.byId("alphabet_explorer")!!
        assertEquals(33, AchievementRules.target(def, s))
        assertEquals(1, AchievementRules.progress(def, s))
        assertFalse(AchievementRules.reached(def, s))
    }

    @Test
    fun `идеальный урок - не меньше 3 проверенных заданий и разные уроки`() {
        assertEquals(0, stats(listOf(run("alphabet-01", day0, correct = 1, graded = 1))).perfectLessons)
        assertEquals(0, stats(listOf(run("alphabet-01", day0, correct = 2, graded = 3))).perfectLessons)
        val perfect = run("alphabet-01", day0, correct = 3, graded = 3)
        assertTrue("perfectionist" in unlocked(listOf(perfect)))
        // Пять идеальных повторов одного урока — это один урок.
        assertEquals(1, stats(List(5) { perfect.copy(finishedAtMs = perfect.finishedAtMs + it) }).perfectLessons)
    }

    @Test
    fun `первый день - выполнена дневная цель, а не просто урок`() {
        assertFalse("first_day" in unlocked(listOf(run("alphabet-01", day0, minutes = 4)), goal = 5))
        assertTrue("first_day" in unlocked(listOf(run("alphabet-01", day0, minutes = 3), run("alphabet-02", day0, hour = 13, minutes = 2)), goal = 5))
    }

    @Test
    fun `повторение ошибок - в разные дни, несколько за день считаются одним`() {
        val sameDay = List(5) { run("alphabet-01~review", day0, hour = 8 + it) }
        assertEquals(1, stats(sameDay).reviewDays)
        val fiveDays = List(5) { run("alphabet-01~review", day0.plusDays(it.toLong())) }
        assertTrue("consistent_practice" in unlocked(fiveDays))
        // Повтор ошибок демо-урока не считается.
        assertEquals(0, stats(List(5) { run("alphabet-02~review", day0.plusDays(it.toLong())) }).reviewDays)
    }

    @Test
    fun `серия - самая длинная за всё время, заморозка держит, но не прибавляет`() {
        val runs = (0L..2L).map { run("alphabet-01", day0.plusDays(it)) }
        assertEquals(3, stats(runs).bestStreak)
        val withFreeze = listOf(run("alphabet-01", day0), run("alphabet-01", day0.plusDays(1)), run("alphabet-01", day0.plusDays(3)))
        assertEquals(3, stats(withFreeze, setOf(day0.plusDays(2))).bestStreak)
        assertEquals(2, stats(withFreeze).bestStreak)
        assertEquals(3, stats(runs + run("alphabet-01", day0.plusDays(10))).bestStreak)
    }

    @Test
    fun `XP - за уроки за всё время, награды не влияют`() {
        val runs = listOf(run("alphabet-01", day0, xp = 60), run("alphabet-02", day0, xp = 45))
        assertEquals(105, stats(runs).lessonXp)
        assertTrue("xp_100" in unlocked(runs))
        val once = unlocked(runs)
        assertTrue(AchievementRules.newlyUnlocked(stats(runs), once).isEmpty())
    }

    @Test
    fun `другие жестовые языки не учитываются`() {
        val asl = RunRecord("alphabet-01", "asl", at(day0) - 60_000, at(day0), 500, 3, 3)
        assertTrue(unlocked(listOf(asl)).isEmpty())
    }

    @Test
    fun `старые уроки отдельных букв засчитываются своему уровню, а не как новые уроки`() {
        val aliases = mapOf("alphabet-letter_g" to "alphabet-lesson-02", "alphabet-letter_d" to "alphabet-lesson-02")
        val runs = listOf(
            run("alphabet-letter_g", day0), run("alphabet-letter_d", day0, hour = 13),
            run("alphabet-lesson-02", day0, hour = 14),
        )
        val s = AchievementRules.stats(runs, emptySet(), real, verified, 33, 10, zone, aliases)
        // Три записи — один урок (уровень 2) и его буквы с материалом.
        assertEquals(1, s.lessonsCompleted)
        assertEquals(3, s.lettersLearned)
        // Повтор ошибок старого урока буквы — повтор урока уровня.
        val review = AchievementRules.stats(listOf(run("alphabet-letter_g~review", day0)), emptySet(), real, verified, 33, 10, zone, aliases)
        assertEquals(1, review.reviewDays)
    }

    @Test
    fun `буквы, засчитанные ИИ, считаются выученными, но не дважды`() {
        val runs = listOf(run("alphabet-01", day0))
        val s = AchievementRules.stats(runs, emptySet(), real, verified, 33, 10, zone, aiVerifiedLetters = setOf("А", "Б", "В", "Г"))
        // «А» — и по уроку, и по ИИ: одна буква. Итого А, Б, В, Г.
        assertEquals(4, s.lettersLearned)
    }
}
