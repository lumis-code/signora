package com.signora.app.data.achievements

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
import kotlinx.coroutines.flow.Flow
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
    private val zone: () -> ZoneId = { ZoneId.systemDefault() },
    private val now: () -> Long = System::currentTimeMillis,
) {
    private val dao get() = db.achievementDao()
    private val mutex = Mutex()

    /** Что считается уроком: настоящие уроки РЖЯ и уровни главы «Алфавит». Читается один раз. */
    private data class CourseScope(val realLessonIds: Set<String>, val alphabetLessonIds: List<String>)
    private var scopeCache: CourseScope? = null

    private suspend fun scope(): CourseScope = scopeCache ?: run {
        val course = catalog.courseFor(SignLanguages.RSL_ID)
        val alphabet = course?.modules?.firstOrNull { it.id == ALPHABET_CHAPTER }?.lessons?.map { it.id }.orEmpty()
        CourseScope(content.realLessonIds(), alphabet).also { scopeCache = it }
    }

    private fun records(runs: List<LessonRunEntity>) =
        runs.map { RunRecord(it.lessonId, it.language, it.finishedAtMs, it.xp, it.correctFirstTry, it.graded) }

    private suspend fun stats(runs: List<LessonRunEntity>, frozen: Set<LocalDate>): AchievementStats {
        val s = scope()
        return AchievementRules.stats(records(runs), frozen, s.realLessonIds, s.alphabetLessonIds, zone())
    }

    /** Состояние для экрана. Обновляется само, когда меняется журнал или открывается достижение. */
    val state: Flow<AchievementsState> = combine(
        dao.runs(),
        dao.freezeUses().map { list -> list.map { LocalDate.parse(it.day) }.toSet() },
        dao.all(),
    ) { runs, frozen, unlocked -> Triple(runs, frozen, unlocked) }
        .map { (runs, frozen, unlocked) ->
            val st = stats(runs, frozen)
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
            val st = AchievementRules.stats(records(runs), frozen, s.realLessonIds, s.alphabetLessonIds, zone())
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

    private companion object {
        const val ALPHABET_CHAPTER = "alphabet"
    }
}
