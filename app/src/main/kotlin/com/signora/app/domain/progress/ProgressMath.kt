package com.signora.app.domain.progress

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/** Подсчёты прогресса из журнала. Чистые функции, покрыты тестами. */
object ProgressMath {

    /** Сколько дней подряд (включая сегодня или вчера) ученик проходил хотя бы один урок. */
    fun streakDays(runFinishTimes: List<Long>, today: LocalDate, zone: ZoneId): Int {
        val days = runFinishTimes.map { Instant.ofEpochMilli(it).atZone(zone).toLocalDate() }.toSet()
        var day = if (today in days) today else today.minusDays(1)
        var count = 0
        while (day in days) {
            count++
            day = day.minusDays(1)
        }
        return count
    }

    /** Минуты обучения за сегодня (по длительности уроков, минимум 1 минута за урок). */
    fun todayMinutes(runs: List<LessonRun>, today: LocalDate, zone: ZoneId): Int =
        runs.filter { Instant.ofEpochMilli(it.finishedAtMs).atZone(zone).toLocalDate() == today }
            .sumOf { ((it.finishedAtMs - it.startedAtMs) / 60_000L).toInt().coerceAtLeast(1) }
}
