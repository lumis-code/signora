package com.signora.app.domain.achievements

import com.signora.app.domain.plan.ChapterGate
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/*
 * Достижения. Чистый Kotlin, покрыт тестами.
 *
 * Всё считается из того же журнала, что и прогресс (прохождения уроков, заморозки):
 * второй системы прогресса или XP нет. Повтор одного и того же урока не продвигает
 * «учебные» достижения: считаются разные уроки, выученные буквы и разные дни. Награда за достижение — XP, которые добавляются
 * к «заработано» и балансу, но НЕ участвуют в XP-достижениях (иначе награды запускали бы
 * друг друга по кругу).
 */

enum class AchievementCategory { LEARNING, CONSISTENCY, MASTERY, XP }

/** Что измеряет достижение. */
enum class Metric {
    /** Разные настоящие уроки, пройденные хотя бы раз. Повторы, демо и «повтор ошибок» не считаются. */
    LESSONS_COMPLETED,
    /** Выученные буквы: буквы пройденных уроков, у которых есть настоящий материал (не заглушки). */
    LETTERS_LEARNED,
    /** Выучены все буквы главы «Алфавит» (цель = число букв в главе). */
    ALPHABET_COMPLETE,
    /** Дни, когда выполнена дневная цель по минутам. */
    DAILY_GOAL_DAYS,
    /** Самая длинная серия за всё время (дни подряд, как на главной). */
    BEST_STREAK,
    /** Разные уроки, пройденные без ошибок, где проверялось не меньше [AchievementRules.MIN_GRADED] заданий. */
    PERFECT_LESSONS,
    /** Разные дни, в которые пройдено «повторение ошибок» настоящего урока. */
    REVIEW_DAYS,
    /** XP, заработанные за уроки за всё время (без наград за достижения; траты не вычитаются). */
    LESSON_XP,
    /** Пройден итоговый уровень главы 2 «Первые слова» (значок «Знакомство»). */
    WORDS_CHAPTER_COMPLETE,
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
        AchievementDef("first_words_intro", AchievementCategory.LEARNING, Metric.WORDS_CHAPTER_COMPLETE, 1, 100),

        AchievementDef("first_day", AchievementCategory.CONSISTENCY, Metric.DAILY_GOAL_DAYS, 1, 25),
        AchievementDef("streak_3", AchievementCategory.CONSISTENCY, Metric.BEST_STREAK, 3, 50),
        AchievementDef("streak_7", AchievementCategory.CONSISTENCY, Metric.BEST_STREAK, 7, 100),
        AchievementDef("streak_14", AchievementCategory.CONSISTENCY, Metric.BEST_STREAK, 14, 150),
        AchievementDef("streak_30", AchievementCategory.CONSISTENCY, Metric.BEST_STREAK, 30, 300),

        AchievementDef("perfectionist", AchievementCategory.MASTERY, Metric.PERFECT_LESSONS, 1, 50),
        AchievementDef("consistent_practice", AchievementCategory.MASTERY, Metric.REVIEW_DAYS, 5, 75),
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
    val startedAtMs: Long,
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
    val dailyGoalDays: Int = 0,
    val bestStreak: Int = 0,
    val perfectLessons: Int = 0,
    val reviewDays: Int = 0,
    val lessonXp: Int = 0,
    /** 1 — пройден итоговый уровень главы 2, иначе 0. */
    val wordsChapterDone: Int = 0,
)

object AchievementRules {
    /** Изучаемый язык, контент которого сейчас есть. ASL/BSL не учитываются. */
    const val LANGUAGE = "rsl"
    const val REVIEW_SUFFIX = "~review"
    /** Сколько проверенных заданий нужно, чтобы урок без ошибок считался мастерством. */
    const val MIN_GRADED = 3

    /**
     * Посчитать статистику по журналу.
     * [realLessonIds] — настоящие уроки курса (без демо);
     * [verifiedLetters] — урок → буквы, для которых в его файле есть настоящий материал;
     * [alphabetTotal] — сколько букв в главе «Алфавит»; [dailyGoalMinutes] — дневная цель ученика;
     * [aliases] — старый id урока → нынешний (уроки отдельных букв → урок их уровня):
     *   прохождения старых уроков засчитываются уровню и не считаются отдельными уроками.
     */
    fun stats(
        runs: List<RunRecord>,
        frozenDays: Set<LocalDate>,
        realLessonIds: Set<String>,
        verifiedLetters: Map<String, Set<String>>,
        alphabetTotal: Int,
        dailyGoalMinutes: Int,
        zone: ZoneId,
        aliases: Map<String, String> = emptyMap(),
        /** Буквы, которые засчитал распознаватель (ИИ) в пройденных уроках. */
        aiVerifiedLetters: Set<String> = emptySet(),
    ): AchievementStats {
        fun canon(id: String): String {
            val base = id.removeSuffix(REVIEW_SUFFIX)
            val mapped = aliases[base] ?: base
            return if (id.endsWith(REVIEW_SUFFIX)) mapped + REVIEW_SUFFIX else mapped
        }
        val raw = runs.filter { it.language == LANGUAGE }
        val mine = raw.map { it.copy(lessonId = canon(it.lessonId)) }
        // Настоящие прохождения: не демо и не «повтор ошибок».
        val real = mine.filter { it.lessonId in realLessonIds && !it.lessonId.endsWith(REVIEW_SUFFIX) }
        val completed = real.map { it.lessonId }.toSet()
        val reviews = mine.filter {
            it.lessonId.endsWith(REVIEW_SUFFIX) && it.lessonId.removeSuffix(REVIEW_SUFFIX) in realLessonIds
        }
        // Минуты по дням — как дневная цель на главной (минимум 1 минута за урок).
        val minutesByDay = mine.groupBy { day(it.finishedAtMs, zone) }
            .mapValues { (_, list) -> list.sumOf { ((it.finishedAtMs - it.startedAtMs) / 60_000L).toInt().coerceAtLeast(1) } }
        // Серия — как на главной: по всем урокам языка и дням с заморозкой.
        val streakDays = mine.map { day(it.finishedAtMs, zone) }.toSet()
        return AchievementStats(
            lessonsCompleted = completed.size,
            // Буквы — по самим прохождениям (до замены id): старый урок буквы без материала
            // не делает «выученными» буквы всего уровня.
            lettersLearned = (raw.filter { !it.lessonId.endsWith(REVIEW_SUFFIX) }
                .flatMap { verifiedLetters[it.lessonId].orEmpty() } + aiVerifiedLetters).toSet().size,
            alphabetTotal = alphabetTotal,
            dailyGoalDays = minutesByDay.count { (_, m) -> dailyGoalMinutes > 0 && m >= dailyGoalMinutes },
            bestStreak = longestStreak(streakDays, frozenDays),
            perfectLessons = real.filter { it.graded >= MIN_GRADED && it.correctFirstTry == it.graded }
                .map { it.lessonId }.toSet().size,
            reviewDays = reviews.map { day(it.finishedAtMs, zone) }.toSet().size,
            lessonXp = mine.sumOf { it.xp },
            wordsChapterDone = if (mine.any { it.lessonId == ChapterGate.WORDS_FINAL_LEVEL }) 1 else 0,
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
            Metric.DAILY_GOAL_DAYS -> stats.dailyGoalDays
            Metric.BEST_STREAK -> stats.bestStreak
            Metric.PERFECT_LESSONS -> stats.perfectLessons
            Metric.REVIEW_DAYS -> stats.reviewDays
            Metric.LESSON_XP -> stats.lessonXp
            Metric.WORDS_CHAPTER_COMPLETE -> stats.wordsChapterDone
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
