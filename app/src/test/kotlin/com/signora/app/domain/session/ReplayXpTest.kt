package com.signora.app.domain.session

import com.signora.app.domain.session.ReplayXp.Kind
import com.signora.app.domain.session.ReplayXp.PastRun
import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneId

class ReplayXpTest {
    private val zone = ZoneId.of("Asia/Almaty")
    private val day = LocalDate.of(2026, 11, 29)
    private fun at(d: LocalDate, hour: Int) = d.atTime(hour, 0).atZone(zone).toInstant().toEpochMilli()
    private fun award(past: List<PastRun>, now: Long, id: String = "alphabet-01") = ReplayXp.award(id, 30, past, now, zone)

    @Test
    fun `первое прохождение - полный XP`() {
        assertEquals(ReplayXp.Award(30, Kind.First), award(emptyList(), at(day, 10)))
    }

    @Test
    fun `первый повтор за день - половина, дальше ноль`() {
        val first = PastRun("alphabet-01", at(day, 9), 30)
        assertEquals(ReplayXp.Award(15, Kind.Replay), award(listOf(first), at(day, 10)))
        val replay = PastRun("alphabet-01", at(day, 10), 15)
        assertEquals(ReplayXp.Award(0, Kind.NoReward), award(listOf(first, replay), at(day, 11)))
        val empty = PastRun("alphabet-01", at(day, 11), 0)
        assertEquals(ReplayXp.Award(0, Kind.NoReward), award(listOf(first, replay, empty), at(day, 12)))
    }

    @Test
    fun `на следующий день повтор снова даёт половину`() {
        val past = listOf(PastRun("alphabet-01", at(day, 9), 30), PastRun("alphabet-01", at(day, 10), 15))
        assertEquals(ReplayXp.Award(15, Kind.Replay), award(past, at(day.plusDays(1), 9)))
    }

    @Test
    fun `перевод часов назад не открывает новый день`() {
        val past = listOf(PastRun("alphabet-01", at(day, 9), 30), PastRun("alphabet-01", at(day, 10), 15))
        assertEquals(ReplayXp.Award(0, Kind.NoReward), award(past, at(day.minusDays(3), 9)))
    }

    @Test
    fun `повторение ошибок считается повтором своего урока`() {
        val past = listOf(PastRun("alphabet-01", at(day, 9), 30))
        assertEquals(Kind.Replay, award(past, at(day, 10), id = "alphabet-01~review").kind)
        val withReview = past + PastRun("alphabet-01~review", at(day, 10), 15)
        assertEquals(Kind.NoReward, award(withReview, at(day, 11)).kind)
    }

    @Test
    fun `другие уроки не влияют`() {
        val past = listOf(PastRun("alphabet-02", at(day, 9), 30), PastRun("alphabet-02", at(day, 10), 15))
        assertEquals(Kind.First, award(past, at(day, 11)).kind)
    }
}
