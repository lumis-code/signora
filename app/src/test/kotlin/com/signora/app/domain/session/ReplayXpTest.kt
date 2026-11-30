package com.signora.app.domain.session

import com.signora.app.domain.session.ReplayXp.Kind
import com.signora.app.domain.session.ReplayXp.PastRun
import org.junit.Assert.assertEquals
import org.junit.Test

/** XP — только за первое прохождение урока; любой повтор — 0, в любой день. */
class ReplayXpTest {
    private fun run(id: String, t: Long, xp: Int = 30) = PastRun(id, t, xp)
    private fun award(past: List<PastRun>, id: String = "alphabet-01") = ReplayXp.award(id, 30, past)

    @Test
    fun `первое прохождение - полный XP`() {
        assertEquals(ReplayXp.Award(30, Kind.First), award(emptyList()))
    }

    @Test
    fun `первый и второй повтор - ноль`() {
        val first = run("alphabet-01", 1_000)
        assertEquals(ReplayXp.Award(0, Kind.Replay), award(listOf(first)))
        assertEquals(ReplayXp.Award(0, Kind.Replay), award(listOf(first, run("alphabet-01", 2_000, 0))))
    }

    @Test
    fun `другой день и перевод часов не возвращают XP`() {
        // Решение не зависит от времени: важен только факт прохождения в журнале.
        val past = listOf(run("alphabet-01", 1_000))
        assertEquals(0, award(past).xp)
    }

    @Test
    fun `прохождения до обновления (старые записи с XP за повтор) считаются пройденными`() {
        val legacy = listOf(run("alphabet-01", 1, 30), run("alphabet-01", 2, 15), run("alphabet-01", 3, 0))
        assertEquals(Kind.Replay, award(legacy).kind)
    }

    @Test
    fun `повторение ошибок - это повтор своего урока`() {
        val past = listOf(run("alphabet-01", 1_000))
        assertEquals(ReplayXp.Award(0, Kind.Replay), award(past, id = "alphabet-01~review"))
    }

    @Test
    fun `другие уроки не влияют`() {
        assertEquals(Kind.First, award(listOf(run("alphabet-lesson-02", 1)), id = "alphabet-01").kind)
    }

    @Test
    fun `уровень после старых уроков отдельных букв - XP только разница`() {
        val legacy = setOf("alphabet-letter_d", "alphabet-letter_ye")
        // За одну букву уровня уже дали 32 XP: за уровень (60 XP) — только 28.
        val past = listOf(PastRun("alphabet-letter_d", 1, 32))
        assertEquals(ReplayXp.Award(28, Kind.First), ReplayXp.award("alphabet-level-02", 60, past, legacy))
        // Старые буквы дали больше, чем стоит уровень, — 0, без минуса.
        val many = listOf(PastRun("alphabet-letter_d", 1, 40), PastRun("alphabet-letter_ye", 2, 40))
        assertEquals(ReplayXp.Award(0, Kind.Replay), ReplayXp.award("alphabet-level-02", 60, many, legacy))
        // Сам уровень уже пройден — 0 при любом раскладе.
        assertEquals(0, ReplayXp.award("alphabet-level-02", 60, listOf(PastRun("alphabet-level-02", 3, 60)), legacy).xp)
        // Чужие уроки букв не влияют.
        assertEquals(60, ReplayXp.award("alphabet-level-02", 60, listOf(PastRun("alphabet-letter_b", 1, 32)), legacy).xp)
    }
}
