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
}
