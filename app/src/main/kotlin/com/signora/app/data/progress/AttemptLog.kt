package com.signora.app.data.progress

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import com.signora.app.data.db.AttemptEntity
import com.signora.app.data.db.LessonRunEntity
import com.signora.app.data.db.ProgressDao
import com.signora.app.domain.progress.Attempt
import com.signora.app.domain.progress.LessonRun
import com.signora.app.domain.progress.ProgressMath
import com.signora.app.domain.progress.ProgressSummary
import com.signora.app.domain.session.LessonSession
import com.signora.app.domain.session.ReplayXp
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import java.time.LocalDate
import java.time.ZoneId

/**
 * Журнал обучения: попытки и пройденные уроки (Room, на телефоне).
 * Всё, что показывает прогресс, считается отсюда. Позже — синхронизация с Supabase.
 */
interface AttemptLog {
    suspend fun record(attempt: Attempt)
    /** Записать прохождение. Возвращает реально начисленную награду (повторы дают меньше). */
    suspend fun finishLesson(run: LessonRun): ReplayXp.Award
    fun summary(language: String): Flow<ProgressSummary>
}

class RoomAttemptLog(
    private val dao: ProgressDao,
    private val legacyStore: DataStore<Preferences>,
    private val zone: () -> ZoneId = { ZoneId.systemDefault() },
    private val today: () -> LocalDate = { LocalDate.now() },
    /** Дни, закрытые заморозкой серии (из магазина). */
    private val frozenDays: Flow<Set<LocalDate>> = kotlinx.coroutines.flow.flowOf(emptySet()),
    /** Транзакция базы (в приложении — Room withTransaction). */
    private val inTransaction: suspend (suspend () -> Unit) -> Unit = { it() },
    private val now: () -> Long = System::currentTimeMillis,
) : AttemptLog {

    override suspend fun record(attempt: Attempt) = dao.insertAttempt(
        AttemptEntity(
            timestampMs = attempt.timestampMs,
            language = attempt.language,
            lessonId = attempt.lessonId,
            exerciseType = attempt.exerciseType,
            signId = attempt.signId,
            correct = attempt.correct,
            score = attempt.score,
            attemptNumber = attempt.attemptNumber,
        ),
    )

    private val finishMutex = Mutex()

    override suspend fun finishLesson(run: LessonRun): ReplayXp.Award = finishMutex.withLock {
        val past = dao.runsNow()
        // То же прохождение уже записано (повторная отправка): второй раз не награждаем.
        past.firstOrNull { it.lessonId == run.lessonId && it.startedAtMs == run.startedAtMs }?.let {
            return@withLock ReplayXp.Award(it.xp, ReplayXp.Kind.First)
        }
        val award = ReplayXp.award(
            lessonId = run.lessonId,
            earnedXp = run.xp,
            past = past.map { ReplayXp.PastRun(it.lessonId, it.finishedAtMs, it.xp) },
            legacyIds = run.legacyIds,
        )
        dao.insertRun(
            LessonRunEntity(
                lessonId = run.lessonId,
                language = run.language,
                startedAtMs = run.startedAtMs,
                finishedAtMs = run.finishedAtMs,
                xp = award.xp,
                correctFirstTry = run.correctFirstTry,
                graded = run.graded,
            ),
        )
        award
    }

    override fun summary(language: String): Flow<ProgressSummary> =
        combine(
            dao.runs(), dao.weakSigns(language, limit = 20), frozenDays,
            dao.practisedSigns(language, LessonSession.PRACTICE_SELF), dao.aiVerifiedSigns(language),
        ) { runs, weak, frozen, practised, verified ->
            val mine = runs.filter { it.language == language }.map {
                LessonRun(it.lessonId, it.language, it.startedAtMs, it.finishedAtMs, it.xp, it.correctFirstTry, it.graded)
            }
            ProgressSummary(
                totalXp = mine.sumOf { it.xp },
                completedLessonIds = mine.map { it.lessonId }.toSet(),
                todayMinutes = ProgressMath.todayMinutes(mine, today(), zone()),
                streakDays = ProgressMath.streakDays(mine.map { it.finishedAtMs }, today(), zone(), frozen),
                weakSignIds = weak.map { it.signId },
                practisedSignIds = practised.toSet(),
                aiVerifiedSignIds = verified.toSet(),
            )
        }

    /**
     * Переносит прогресс из первой версии приложения (DataStore: completed_lessons, xp)
     * в журнал. Выполняется один раз, потом старые ключи удаляются.
     *
     * Все уроки пишутся одной транзакцией. Время переноса запоминается до записи: если перенос
     * прервётся до удаления старых ключей, повтор запишет те же (урок, начало), уникальный индекс
     * их пропустит — XP не удвоится.
     */
    suspend fun migrateLegacy() {
        val prefs = legacyStore.data.first()
        val completed = prefs[LEGACY_COMPLETED].orEmpty()
        val xp = prefs[LEGACY_XP] ?: 0
        if (completed.isEmpty() && xp == 0) return
        val at = prefs[LEGACY_AT] ?: now().also { t -> legacyStore.edit { it[LEGACY_AT] = t } }
        inTransaction {
            completed.sorted().forEachIndexed { i, id ->
                dao.insertRun(LessonRunEntity(lessonId = id, language = "rsl", startedAtMs = at, finishedAtMs = at,
                    xp = if (i == 0) xp else 0, correctFirstTry = 0, graded = 0))
            }
        }
        legacyStore.edit { it.remove(LEGACY_COMPLETED); it.remove(LEGACY_XP); it.remove(LEGACY_AT) }
    }

    private companion object {
        val LEGACY_COMPLETED = stringSetPreferencesKey("completed_lessons")
        val LEGACY_XP = intPreferencesKey("xp")
        /** Время начатого переноса (одно на все повторы). */
        val LEGACY_AT = longPreferencesKey("legacy_migration_at")
    }
}
