package com.signora.app

import android.database.sqlite.SQLiteDatabase
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.signora.app.data.db.LessonRunEntity
import com.signora.app.data.db.SignoraDatabase
import com.signora.app.data.db.XpSpendEntity
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Обновление существующей установки: база версии 2 (до достижений) открывается новой
 * версией приложения. Прогресс, XP и покупки сохраняются, таблица достижений появляется.
 */
@RunWith(AndroidJUnit4::class)
class DatabaseMigrationTest {
    private val ctx = InstrumentationRegistry.getInstrumentation().targetContext
    private val name = "migration-test.db"

    @Before @After fun clean() { ctx.deleteDatabase(name) }

    @Test fun migrate2to3KeepsProgress() = runBlocking {
        // 1) Наполняем базу и делаем её «версией 2»: убираем таблицу достижений и номер версии.
        SignoraDatabase.create(ctx, name).apply {
            progressDao().insertRun(LessonRunEntity(lessonId = "alphabet-01", language = "rsl", startedAtMs = 1, finishedAtMs = 2, xp = 396, correctFirstTry = 1, graded = 1))
            economyDao().insertSpend(XpSpendEntity("p1", "streak_freeze", 200, 3, "2026-11-28"))
            close()
        }
        SQLiteDatabase.openDatabase(ctx.getDatabasePath(name).path, null, SQLiteDatabase.OPEN_READWRITE).use { raw ->
            raw.execSQL("DROP TABLE achievements")
            raw.version = 2
        }
        // 2) Открываем как обновлённое приложение: срабатывает MIGRATION_2_3.
        val db = SignoraDatabase.create(ctx, name)
        try {
            val w = com.signora.app.data.economy.EconomyRepository(db).wallet.first()
            assertEquals(396, w.earnedXp)
            assertEquals(200, w.spentXp)
            assertEquals(1, db.progressDao().runs().first().size)
            assertTrue(db.achievementDao().allNow().isEmpty())
            assertEquals(3, db.openHelper.readableDatabase.version)
        } finally {
            db.close()
        }
    }
}
