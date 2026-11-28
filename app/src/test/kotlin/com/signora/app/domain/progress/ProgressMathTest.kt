package com.signora.app.domain.progress

import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneOffset

class ProgressMathTest {
    private val zone = ZoneOffset.UTC
    private val today = LocalDate.of(2026, 11, 28)
    private fun at(day: LocalDate, hour: Int = 12) = day.atTime(hour, 0).toInstant(zone).toEpochMilli()

    @Test
    fun `серия считает дни подряд до сегодня`() {
        val times = listOf(at(today), at(today.minusDays(1)), at(today.minusDays(2)), at(today.minusDays(4)))
        assertEquals(3, ProgressMath.streakDays(times, today, zone))
    }

    @Test
    fun `серия не обнуляется, если сегодня ещё не занимались`() {
        val times = listOf(at(today.minusDays(1)), at(today.minusDays(2)))
        assertEquals(2, ProgressMath.streakDays(times, today, zone))
    }

    @Test
    fun `серия ноль после пропуска`() {
        assertEquals(0, ProgressMath.streakDays(listOf(at(today.minusDays(3))), today, zone))
    }

    @Test
    fun `минуты за сегодня`() {
        val runs = listOf(
            LessonRun("a", "rsl", at(today, 10), at(today, 10) + 5 * 60_000, 10, 1, 1),
            LessonRun("b", "rsl", at(today, 11), at(today, 11) + 20_000, 10, 1, 1),
            LessonRun("c", "rsl", at(today.minusDays(1)), at(today.minusDays(1)) + 9 * 60_000, 10, 1, 1),
        )
        assertEquals(6, ProgressMath.todayMinutes(runs, today, zone))
    }
}
