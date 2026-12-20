package com.signora.app.data.progress

import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.mutablePreferencesOf
import androidx.datastore.preferences.core.stringSetPreferencesKey
import com.signora.app.data.db.AttemptEntity
import com.signora.app.data.db.LessonRunEntity
import com.signora.app.data.db.ProgressDao
import com.signora.app.data.db.SignStat
import com.signora.app.testing.FakePreferencesStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Перенос прогресса первой версии: одной транзакцией и без двойного XP при повторе. */
class LegacyMigrationTest {
    private val completedKey = stringSetPreferencesKey("completed_lessons")
    private val xpKey = intPreferencesKey("xp")

    /** Таблица lesson_runs в памяти с тем же уникальным индексом (урок, начало) и вставкой IGNORE. */
    private class Dao : ProgressDao {
        val runs = mutableListOf<LessonRunEntity>()
        override suspend fun insertAttempt(attempt: AttemptEntity) = Unit
        override suspend fun insertRun(run: LessonRunEntity): Long {
            if (runs.any { it.lessonId == run.lessonId && it.startedAtMs == run.startedAtMs }) return -1
            runs += run
            return runs.size.toLong()
        }
        override fun runs(): Flow<List<LessonRunEntity>> = emptyFlow()
        override suspend fun runsNow() = runs.toList()
        override fun practisedSigns(language: String, selfType: String): Flow<List<String>> = emptyFlow()
        override fun aiVerifiedSigns(language: String): Flow<List<String>> = emptyFlow()
        override suspend fun aiVerifiedSignsNow(language: String) = emptyList<String>()
        override fun weakSigns(language: String, limit: Int): Flow<List<SignStat>> = emptyFlow()
    }

    private var clock = 1_000L
    private var transactions = 0

    private fun log(dao: Dao, store: FakePreferencesStore) = RoomAttemptLog(
        dao, store,
        inTransaction = { block -> transactions++; block() },
        now = { clock },
    )

    private fun legacy() = mutablePreferencesOf(completedKey to setOf("lesson_2", "lesson_1"), xpKey to 70)

    @Test
    fun migratesOnceInOneTransactionAndRemovesOldKeys() = runTest {
        val dao = Dao()
        val store = FakePreferencesStore(legacy())
        log(dao, store).migrateLegacy()

        assertEquals(listOf("lesson_1", "lesson_2"), dao.runs.map { it.lessonId })
        assertEquals(70, dao.runs.sumOf { it.xp })
        assertEquals(1, transactions)
        assertNull(store.current[completedKey])
        assertNull(store.current[xpKey])

        log(dao, store).migrateLegacy()
        assertEquals("второй запуск ничего не добавляет", 2, dao.runs.size)
    }

    @Test
    fun interruptedMigrationRepeatedLaterDoesNotDoubleXp() = runTest {
        val dao = Dao()
        // Записи в журнал прошли, а удалить старые ключи не удалось (приложение закрыли).
        val store = FakePreferencesStore(legacy()) { old, new -> old[xpKey] != null && new[xpKey] == null }
        runCatching { log(dao, store).migrateLegacy() }
        assertEquals(2, dao.runs.size)

        store.failIf = { _, _ -> false }
        clock = 999_000L
        log(dao, store).migrateLegacy()

        assertEquals("уроки не задвоились", 2, dao.runs.size)
        assertEquals("XP не удвоились", 70, dao.runs.sumOf { it.xp })
        assertTrue("время переноса то же, что в первый раз", dao.runs.all { it.startedAtMs == 1_000L })
        assertNull(store.current[xpKey])
    }

    @Test
    fun nothingToMigrate() = runTest {
        val dao = Dao()
        log(dao, FakePreferencesStore()).migrateLegacy()
        assertTrue(dao.runs.isEmpty())
        assertEquals(0, transactions)
    }
}
