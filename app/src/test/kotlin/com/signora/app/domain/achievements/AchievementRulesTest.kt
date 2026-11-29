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
    private val real = setOf("alphabet-01", "alphabet-letter-02", "alphabet-letter-03", "alphabet-letter-04", "alphabet-letter-05")
    private val alphabet = (listOf("alphabet-01") + (2..33).map { "alphabet-letter-%02d".format(it) })

    private fun at(d: LocalDate, hour: Int = 12) = d.atTime(hour, 0).atZone(zone).toInstant().toEpochMilli()
    private fun run(id: String, d: LocalDate, xp: Int = 30, correct: Int = 1, graded: Int = 1, hour: Int = 12) =
        RunRecord(id, "rsl", at(d, hour), xp, correct, graded)

    private fun stats(runs: List<RunRecord>, frozen: Set<LocalDate> = emptySet()) =
        AchievementRules.stats(runs, frozen, real, alphabet, zone)

    private fun unlocked(runs: List<RunRecord>, frozen: Set<LocalDate> = emptySet(), already: Set<String> = emptySet()) =
        AchievementRules.newlyUnlocked(stats(runs, frozen), already).map { it.id }.toSet()

    @Test
    fun `каталог - 19 достижений, id уникальны, награды как в задании`() {
        val all = AchievementCatalog.all
        assertEquals(19, all.size)
        assertEquals(all.size, all.map { it.id }.toSet().size)
        assertEquals(25, AchievementCatalog.byId("first_steps")!!.reward)
        assertEquals(300, AchievementCatalog.byId("xp_5000")!!.reward)
        assertEquals(200, AchievementCatalog.byId("alphabet_explorer")!!.reward)
    }

    @Test
    fun `ничего не сделано - ничего не открыто`() {
        assertTrue(unlocked(emptyList()).isEmpty())
    }

    @Test
    fun `первый урок открывает сразу несколько достижений`() {
        val got = unlocked(listOf(run("alphabet-01", day0, correct = 1, graded = 1)))
        assertEquals(setOf("first_steps", "first_day", "perfectionist"), got)
    }

    @Test
    fun `уроки - повторы считаются, демо и повтор ошибок нет`() {
        val runs = List(5) { run("alphabet-01", day0, hour = 8 + it, correct = 0) } +
            run("alphabet-02", day0) + run("alphabet-01~review", day0)
        val s = stats(runs)
        assertEquals(5, s.lessonsCompleted)
        assertEquals(4, s.repeatedLessons)
        assertTrue("getting_started" in unlocked(runs))
        assertFalse("consistent_practice" in unlocked(runs))
        val more = runs + run("alphabet-01", day0, hour = 20, correct = 0)
        assertTrue("consistent_practice" in unlocked(more))
    }

    @Test
    fun `буквы - разные уровни алфавита, повтор той же буквы не считается`() {
        val runs = listOf("alphabet-01", "alphabet-letter-02", "alphabet-letter-03", "alphabet-letter-04").map { run(it, day0) } +
            run("alphabet-01", day0, hour = 18)
        assertEquals(4, stats(runs).lettersLearned)
        assertFalse("first_five" in unlocked(runs))
        assertTrue("first_five" in unlocked(runs + run("alphabet-letter-05", day0)))
    }

    @Test
    fun `алфавит - цель из курса, прогресс 1 из 33, пока уроков нет`() {
        val s = stats(listOf(run("alphabet-01", day0)))
        val def = AchievementCatalog.byId("alphabet_explorer")!!
        assertEquals(33, AchievementRules.target(def, s))
        assertEquals(1, AchievementRules.progress(def, s))
        assertFalse(AchievementRules.reached(def, s))
    }

    @Test
    fun `серия - самая длинная за всё время, заморозка держит, но не прибавляет`() {
        val runs = (0L..2L).map { run("alphabet-01", day0.plusDays(it)) } // 3 дня
        assertEquals(3, stats(runs).bestStreak)
        assertTrue("streak_3" in unlocked(runs))
        // 1, 2, (заморожен), 4 → серия 3 дня занятий.
        val withFreeze = listOf(run("alphabet-01", day0), run("alphabet-01", day0.plusDays(1)), run("alphabet-01", day0.plusDays(3)))
        assertEquals(3, stats(withFreeze, setOf(day0.plusDays(2))).bestStreak)
        assertEquals(2, stats(withFreeze).bestStreak)
        // Серия сгорела, но рекорд остался.
        val broken = runs + run("alphabet-01", day0.plusDays(10))
        assertEquals(3, stats(broken).bestStreak)
    }

    @Test
    fun `7 дней подряд открывают и 3, и 7`() {
        val runs = (0L..6L).map { run("alphabet-01", day0.plusDays(it)) }
        val got = unlocked(runs)
        assertTrue("streak_3" in got && "streak_7" in got)
        assertFalse("streak_14" in got)
    }

    @Test
    fun `точность - только уроки без ошибок и с проверенными заданиями`() {
        val runs = listOf(
            run("alphabet-01", day0, correct = 1, graded = 1),
            run("alphabet-01", day0, correct = 0, graded = 1, hour = 13),
            run("alphabet-01", day0, correct = 0, graded = 0, hour = 14), // ничего не проверялось — не «идеально»
        )
        assertEquals(1, stats(runs).perfectLessons)
        val five = List(5) { run("alphabet-01", day0, hour = 8 + it) }
        assertTrue("sharp_memory" in unlocked(five))
    }

    @Test
    fun `XP - за уроки за всё время, траты и награды не влияют`() {
        val runs = listOf(run("alphabet-01", day0, xp = 60), run("alphabet-02", day0, xp = 45)) // демо-XP тоже заработаны
        assertEquals(105, stats(runs).lessonXp)
        assertTrue("xp_100" in unlocked(runs))
        assertFalse("xp_500" in unlocked(runs))
        // Награды за достижения в статистику не входят: она считается только из уроков.
        val once = unlocked(runs)
        val again = AchievementRules.newlyUnlocked(stats(runs), once)
        assertTrue(again.isEmpty())
    }

    @Test
    fun `уже открытые не открываются повторно`() {
        val runs = listOf(run("alphabet-01", day0))
        val first = unlocked(runs)
        assertTrue(unlocked(runs, already = first).isEmpty())
    }

    @Test
    fun `другие жестовые языки не учитываются`() {
        val asl = RunRecord("alphabet-01", "asl", at(day0), 500, 1, 1)
        assertTrue(unlocked(listOf(asl)).isEmpty())
    }
}
