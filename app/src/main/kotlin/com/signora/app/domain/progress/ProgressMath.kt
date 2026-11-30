package com.signora.app.domain.progress

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/** Подсчёты прогресса из журнала. Чистые функции, покрыты тестами. */
object ProgressMath {

    /**
     * Сколько дней подряд (включая сегодня или вчера) ученик проходил хотя бы один урок.
     * Дни из [frozenDays] (заморозка серии) не рвут цепочку, но и не прибавляют к серии.
     */
    fun streakDays(runFinishTimes: List<Long>, today: LocalDate, zone: ZoneId, frozenDays: Set<LocalDate> = emptySet()): Int {
        val active = runFinishTimes.map { Instant.ofEpochMilli(it).atZone(zone).toLocalDate() }.toSet()
        val covered = active + frozenDays
        var day = if (today in covered) today else today.minusDays(1)
        var count = 0
        while (day in covered) {
            if (day in active) count++
            day = day.minusDays(1)
        }
        return count
    }

    fun day(ms: Long, zone: ZoneId): LocalDate = Instant.ofEpochMilli(ms).atZone(zone).toLocalDate()

    /** Минуты обучения за сегодня (по длительности уроков, минимум 1 минута за урок). */
    fun todayMinutes(runs: List<LessonRun>, today: LocalDate, zone: ZoneId): Int =
        runs.filter { Instant.ofEpochMilli(it.finishedAtMs).atZone(zone).toLocalDate() == today }
            .sumOf { ((it.finishedAtMs - it.startedAtMs) / 60_000L).toInt().coerceAtLeast(1) }
}
