package com.signora.app.data.achievements

import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.first
import com.signora.app.domain.profile.DailyGoal
import com.signora.app.data.profile.ProfileRepository
import androidx.room.withTransaction
import com.signora.app.data.content.ContentRepository
import com.signora.app.data.db.AchievementEntity
import com.signora.app.data.db.LessonRunEntity
import com.signora.app.data.db.SignoraDatabase
import com.signora.app.domain.achievements.AchievementCatalog
import com.signora.app.domain.achievements.AchievementDef
import com.signora.app.domain.achievements.AchievementRules
import com.signora.app.domain.achievements.AchievementStats
import com.signora.app.domain.achievements.RunRecord
import com.signora.app.domain.catalog.CourseCatalog
import com.signora.app.domain.model.SignLanguages
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.time.LocalDate
import java.time.ZoneId

/** Достижение для экрана: описание, прогресс и статус. */
data class AchievementView(
    val def: AchievementDef,
    val progress: Int,
    val target: Int,
    /** null = ещё не получено. */
    val unlockedAtMs: Long?,
) {
    val unlocked: Boolean get() = unlockedAtMs != null
    val started: Boolean get() = !unlocked && progress > 0
}

data class AchievementsState(
    val items: List<AchievementView> = emptyList(),
    /** XP, полученные за достижения. */
    val rewardXp: Int = 0,
) {
    val unlockedCount: Int get() = items.count { it.unlocked }
}

/**
 * Достижения поверх существующего журнала (Room). Своих счётчиков прогресса нет:
 * прогресс каждый раз считается из прохождений уроков и заморозок, а в таблицу
 * achievements пишется только факт получения (один раз — id это ключ).
 */
class AchievementRepository(
    private val db: SignoraDatabase,
    private val content: ContentRepository,
    private val catalog: CourseCatalog,
    /** Профиль: нужна дневная цель (достижение «Первый день»). null — цель по умолчанию. */
    private val profiles: ProfileRepository? = null,
    private val zone: () -> ZoneId = { ZoneId.systemDefault() },
    private val now: () -> Long = System::currentTimeMillis,
) {
    private val dao get() = db.achievementDao()
    private val mutex = Mutex()

    /**
     * Что считается обучением:
     * - уроки: настоящие уроки РЖЯ (файлы) и уроки уровней алфавита (один урок на 3 буквы);
     *   демо-уроки из Настроек не считаются. Старые уроки отдельных букв засчитываются
     *   своему уровню (aliases), а не как отдельные уроки;
     * - буквы: только те, для которых есть учебный материал в настоящих уроках. Буква без
     *   материала «выученной» не становится, даже если уровень пройден.
     * Читается один раз за запуск.
     */
    private data class CourseScope(
        val realLessonIds: Set<String>,
        val verifiedLetters: Map<String, Set<String>>,
        val alphabetTotal: Int,
        val aliases: Map<String, String>,
        /** signId буквы алфавита → буква. */
        val letterBySign: Map<String, String>,
    )
    private var scopeCache: CourseScope? = null

    private suspend fun scope(): CourseScope = scopeCache ?: run {
        val course = catalog.courseFor(SignLanguages.RSL_ID)
        val files = content.realLessonIds()
        val alphabet = course?.modules?.firstOrNull { it.id == ALPHABET_CHAPTER }?.lessons.orEmpty()
        val levels = alphabet.filter { it.letters.isNotEmpty() }
        val signs = content.materialSignIds()
        // Уроки глав из слов тоже настоящие уроки (текстовые), демо — нет.
        val real = files + levels.map { it.id } + content.textLessonIds()
        // Урок уровня → его буквы с материалом; старый урок буквы → только эта буква (если есть материал).
        val verified = levels.associate { level -> level.id to level.letters.filter { it.signId in signs }.map { it.char }.toSet() } +
            levels.flatMap { it.letters }.filter { it.legacyLessonId.isNotEmpty() && levels.none { l -> l.id == it.legacyLessonId } }
                .associate { it.legacyLessonId to (if (it.signId in signs) setOf(it.char) else emptySet()) }
        val aliases = levels.flatMap { level ->
            level.letters.map { it.legacyLessonId }.filter { it.isNotEmpty() && it != level.id }.map { it to level.id }
        }.toMap()
        val total = alphabet.sumOf { it.letters.size }.takeIf { it > 0 } ?: ALPHABET_LETTERS
        val letterBySign = levels.flatMap { it.letters }.associate { it.signId to it.char }
        CourseScope(real, verified, total, aliases, letterBySign).also { scopeCache = it }
    }

    /** Буквы, которые засчитал распознаватель (попытки «practice» с оценкой модели). */
    private suspend fun aiLetters(s: CourseScope): Set<String> =
        db.progressDao().aiVerifiedSignsNow(SignLanguages.RSL_ID).mapNotNull { s.letterBySign[it] }.toSet()

    private suspend fun dailyGoal(): Int = profiles?.profile?.first()?.dailyGoal?.minutes ?: DailyGoal.REGULAR.minutes

    private fun records(runs: List<LessonRunEntity>) =
        runs.map { RunRecord(it.lessonId, it.language, it.startedAtMs, it.finishedAtMs, it.xp, it.correctFirstTry, it.graded) }

    private suspend fun stats(runs: List<LessonRunEntity>, frozen: Set<LocalDate>, goal: Int): AchievementStats {
        val s = scope()
        return AchievementRules.stats(records(runs), frozen, s.realLessonIds, s.verifiedLetters, s.alphabetTotal, goal, zone(), s.aliases, aiLetters(s))
    }

    /** Состояние для экрана. Обновляется само, когда меняется журнал или открывается достижение. */
    val state: Flow<AchievementsState> = combine(
        dao.runs(),
        dao.freezeUses().map { list -> list.map { LocalDate.parse(it.day) }.toSet() },
        dao.all(),
        profiles?.profile?.map { it.dailyGoal.minutes } ?: flowOf(DailyGoal.REGULAR.minutes),
    ) { runs, frozen, unlocked, goal -> Quad(runs, frozen, unlocked, goal) }
        .map { (runs, frozen, unlocked, goal) ->
            val st = stats(runs, frozen, goal)
            val byId = unlocked.associateBy { it.id }
            AchievementsState(
                items = AchievementCatalog.all.map { def ->
                    val target = AchievementRules.target(def, st)
                    val got = byId[def.id]
                    AchievementView(def, if (got != null) target else AchievementRules.progress(def, st), target, got?.unlockedAtMs)
                },
                rewardXp = unlocked.sumOf { it.xpReward },
            )
        }
        // Пересчёт статистики по всему журналу — не в главном потоке.
        .flowOn(Dispatchers.Default)

    /** Полученные, но ещё не показанные (очередь уведомлений, по порядку получения). */
    val unnoticed: Flow<List<AchievementDef>> = dao.unnoticed().map { list -> list.mapNotNull { AchievementCatalog.byId(it.id) } }

    /**
     * Проверить условия и открыть достигнутое. Одна транзакция: прогресс читается из базы,
     * запись — только для новых id. Повторный вызов (перезапуск, повтор события) ничего
     * не добавит. Возвращает только что открытые достижения.
     */
    suspend fun evaluate(): List<AchievementDef> = mutex.withLock {
        val s = scope()
        db.withTransaction {
            val runs = dao.runsNow()
            val frozen = dao.freezeUsesNow().map { LocalDate.parse(it.day) }.toSet()
            val st = AchievementRules.stats(records(runs), frozen, s.realLessonIds, s.verifiedLetters, s.alphabetTotal, dailyGoal(), zone(), s.aliases, aiLetters(s))
            val unlocked = dao.allNow().map { it.id }.toSet()
            val t = now()
            AchievementRules.newlyUnlocked(st, unlocked).filter { def ->
                dao.insert(AchievementEntity(def.id, t, def.reward)) != -1L
            }
        }
    }

    suspend fun markNoticed(ids: List<String>) {
        if (ids.isNotEmpty()) dao.markNoticed(ids)
    }

    private data class Quad<A, B, C, D>(val a: A, val b: B, val c: C, val d: D)

    private companion object {
        const val ALPHABET_CHAPTER = "alphabet"
        const val ALPHABET_LETTERS = 33
    }
}
