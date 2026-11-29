package com.signora.app.domain.achievements

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/*
 * Достижения. Чистый Kotlin, покрыт тестами.
 *
 * Всё считается из того же журнала, что и прогресс (прохождения уроков, заморозки):
 * второй системы прогресса или XP нет. Награда за достижение — XP, которые добавляются
 * к «заработано» и балансу, но НЕ участвуют в XP-достижениях (иначе награды запускали бы
 * друг друга по кругу).
 */

enum class AchievementCategory { LEARNING, CONSISTENCY, MASTERY, XP }

/** Что измеряет достижение. */
enum class Metric {
    /** Пройдено уроков (настоящие уроки курса, повторы считаются; демо и «повтор ошибок» — нет). */
    LESSONS_COMPLETED,
    /** Выучено букв: разные уровни главы «Алфавит», пройденные хотя бы раз. */
    LETTERS_LEARNED,
    /** Пройдена вся глава «Алфавит» (цель = число уровней в главе). */
    ALPHABET_COMPLETE,
    /** Был хотя бы один день с пройденным уроком. */
    ACTIVE_DAYS,
    /** Самая длинная серия за всё время (дни подряд, как на главной). */
    BEST_STREAK,
    /** Уроков без единой ошибки (100% точность по проверенным заданиям). */
    PERFECT_LESSONS,
    /** Повторных прохождений уже пройденных уроков. */
    REPEATED_LESSONS,
    /** XP, заработанные за уроки за всё время (без наград за достижения; траты не вычитаются). */
    LESSON_XP,
}

/** Описание достижения. [id] стабилен: хранится в базе, менять нельзя. */
data class AchievementDef(
    val id: String,
    val category: AchievementCategory,
    val metric: Metric,
    /** Цель. Для [Metric.ALPHABET_COMPLETE] берётся из курса (число уровней). */
    val target: Int,
    val reward: Int,
)

object AchievementCatalog {
    val all: List<AchievementDef> = listOf(
        AchievementDef("first_steps", AchievementCategory.LEARNING, Metric.LESSONS_COMPLETED, 1, 25),
        AchievementDef("getting_started", AchievementCategory.LEARNING, Metric.LESSONS_COMPLETED, 5, 50),
        AchievementDef("dedicated_learner", AchievementCategory.LEARNING, Metric.LESSONS_COMPLETED, 10, 75),
        AchievementDef("knowledge_seeker", AchievementCategory.LEARNING, Metric.LESSONS_COMPLETED, 25, 100),
        AchievementDef("learning_enthusiast", AchievementCategory.LEARNING, Metric.LESSONS_COMPLETED, 50, 200),
        AchievementDef("first_five", AchievementCategory.LEARNING, Metric.LETTERS_LEARNED, 5, 50),
        AchievementDef("alphabet_explorer", AchievementCategory.LEARNING, Metric.ALPHABET_COMPLETE, 33, 200),

        AchievementDef("first_day", AchievementCategory.CONSISTENCY, Metric.ACTIVE_DAYS, 1, 25),
        AchievementDef("streak_3", AchievementCategory.CONSISTENCY, Metric.BEST_STREAK, 3, 50),
        AchievementDef("streak_7", AchievementCategory.CONSISTENCY, Metric.BEST_STREAK, 7, 100),
        AchievementDef("streak_14", AchievementCategory.CONSISTENCY, Metric.BEST_STREAK, 14, 150),
        AchievementDef("streak_30", AchievementCategory.CONSISTENCY, Metric.BEST_STREAK, 30, 300),

        AchievementDef("perfectionist", AchievementCategory.MASTERY, Metric.PERFECT_LESSONS, 1, 50),
        AchievementDef("consistent_practice", AchievementCategory.MASTERY, Metric.REPEATED_LESSONS, 5, 75),
        AchievementDef("sharp_memory", AchievementCategory.MASTERY, Metric.PERFECT_LESSONS, 5, 150),

        AchievementDef("xp_100", AchievementCategory.XP, Metric.LESSON_XP, 100, 25),
        AchievementDef("xp_500", AchievementCategory.XP, Metric.LESSON_XP, 500, 75),
        AchievementDef("xp_1000", AchievementCategory.XP, Metric.LESSON_XP, 1000, 150),
        AchievementDef("xp_5000", AchievementCategory.XP, Metric.LESSON_XP, 5000, 300),
    )

    fun byId(id: String): AchievementDef? = all.firstOrNull { it.id == id }
}

/** Одно прохождение урока из журнала. */
data class RunRecord(
    val lessonId: String,
    val language: String,
    val finishedAtMs: Long,
    val xp: Int,
    val correctFirstTry: Int,
    val graded: Int,
)

/** Всё, что нужно для подсчёта прогресса. */
data class AchievementStats(
    val lessonsCompleted: Int = 0,
    val lettersLearned: Int = 0,
    val alphabetTotal: Int = 0,
    val activeDays: Int = 0,
    val bestStreak: Int = 0,
    val perfectLessons: Int = 0,
    val repeatedLessons: Int = 0,
    val lessonXp: Int = 0,
)

object AchievementRules {
    /** Изучаемый язык, контент которого сейчас есть. ASL/BSL не учитываются. */
    const val LANGUAGE = "rsl"
    const val REVIEW_SUFFIX = "~review"

    /**
     * Посчитать статистику по журналу.
     * [realLessonIds] — настоящие уроки курса (без демо), [alphabetLessonIds] — все уровни главы «Алфавит».
     */
    fun stats(
        runs: List<RunRecord>,
        frozenDays: Set<LocalDate>,
        realLessonIds: Set<String>,
        alphabetLessonIds: List<String>,
        zone: ZoneId,
    ): AchievementStats {
        val mine = runs.filter { it.language == LANGUAGE }
        // Настоящие прохождения: не демо и не «повтор ошибок».
        val real = mine.filter { it.lessonId in realLessonIds && !it.lessonId.endsWith(REVIEW_SUFFIX) }
            .sortedBy { it.finishedAtMs }
        val seen = mutableSetOf<String>()
        var repeated = 0
        real.forEach { if (!seen.add(it.lessonId)) repeated++ }
        val activeDays = real.map { day(it.finishedAtMs, zone) }.toSet()
        // Серия — как на главной: по всем урокам языка и дням с заморозкой.
        val streakDays = mine.map { day(it.finishedAtMs, zone) }.toSet()
        return AchievementStats(
            lessonsCompleted = real.size,
            lettersLearned = seen.count { it in alphabetLessonIds },
            alphabetTotal = alphabetLessonIds.size,
            activeDays = activeDays.size,
            bestStreak = longestStreak(streakDays, frozenDays),
            perfectLessons = real.count { it.graded > 0 && it.correctFirstTry == it.graded },
            repeatedLessons = repeated,
            lessonXp = mine.sumOf { it.xp },
        )
    }

    /** Цель достижения (у «Алфавита» — из курса). */
    fun target(def: AchievementDef, stats: AchievementStats): Int =
        if (def.metric == Metric.ALPHABET_COMPLETE && stats.alphabetTotal > 0) stats.alphabetTotal else def.target

    /** Текущий прогресс, не больше цели. */
    fun progress(def: AchievementDef, stats: AchievementStats): Int {
        val value = when (def.metric) {
            Metric.LESSONS_COMPLETED -> stats.lessonsCompleted
            Metric.LETTERS_LEARNED, Metric.ALPHABET_COMPLETE -> stats.lettersLearned
            Metric.ACTIVE_DAYS -> stats.activeDays
            Metric.BEST_STREAK -> stats.bestStreak
            Metric.PERFECT_LESSONS -> stats.perfectLessons
            Metric.REPEATED_LESSONS -> stats.repeatedLessons
            Metric.LESSON_XP -> stats.lessonXp
        }
        return value.coerceAtMost(target(def, stats))
    }

    fun reached(def: AchievementDef, stats: AchievementStats): Boolean =
        progress(def, stats) >= target(def, stats)

    /** Какие достижения открыть сейчас (уже открытые не повторяются). */
    fun newlyUnlocked(stats: AchievementStats, unlocked: Set<String>): List<AchievementDef> =
        AchievementCatalog.all.filter { it.id !in unlocked && reached(it, stats) }

    /**
     * Самая длинная серия: дни подряд, где были уроки или заморозка.
     * Как и на главной, день с заморозкой держит серию, но не прибавляет к ней.
     */
    fun longestStreak(activeDays: Set<LocalDate>, frozenDays: Set<LocalDate>): Int {
        val covered = (activeDays + frozenDays).sorted()
        var best = 0
        var current = 0
        var prev: LocalDate? = null
        for (d in covered) {
            if (prev == null || d != prev.plusDays(1)) current = 0
            if (d in activeDays) current++
            best = maxOf(best, current)
            prev = d
        }
        return best
    }

    private fun day(ms: Long, zone: ZoneId): LocalDate = Instant.ofEpochMilli(ms).atZone(zone).toLocalDate()
}
