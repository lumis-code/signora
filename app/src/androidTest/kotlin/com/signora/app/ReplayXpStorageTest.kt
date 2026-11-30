package com.signora.app

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.signora.app.data.db.SignoraDatabase
import com.signora.app.data.progress.RoomAttemptLog
import com.signora.app.domain.progress.LessonRun
import com.signora.app.domain.session.ReplayXp
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.time.LocalDate
import java.time.ZoneId

/** XP только за первое прохождение: повторы, другие дни, перевод часов и перезапуск дают 0. */
@RunWith(AndroidJUnit4::class)
class ReplayXpStorageTest {
    private val zone = ZoneId.of("Asia/Almaty")
    private val ctx = InstrumentationRegistry.getInstrumentation().targetContext
    private lateinit var db: SignoraDatabase
    private val storeFile = File(ctx.cacheDir, "replay-test.preferences_pb")

    @Before fun setUp() {
        db = SignoraDatabase.inMemory(ctx)
        storeFile.delete()
    }

    @After fun tearDown() { db.close(); storeFile.delete() }

    private fun log() = RoomAttemptLog(
        db.progressDao(),
        PreferenceDataStoreFactory.create(produceFile = { storeFile }),
        zone = { zone },
        today = { LocalDate.of(2026, 11, 29) },
    )

    private fun run(hour: Int, date: LocalDate = LocalDate.of(2026, 11, 29)): LessonRun {
        val t = date.atTime(hour, 0).atZone(zone).toInstant().toEpochMilli()
        return LessonRun("alphabet-01", "rsl", t - 60_000, t, 30, 2, 2)
    }

    @Test fun onlyFirstCompletionGivesXpEvenAfterRestartAndOtherDays() = runBlocking {
        val a = log()
        assertEquals(ReplayXp.Award(30, ReplayXp.Kind.First), a.finishLesson(run(9)))
        assertEquals(ReplayXp.Award(0, ReplayXp.Kind.Replay), a.finishLesson(run(10)))
        assertEquals(ReplayXp.Award(0, ReplayXp.Kind.Replay), a.finishLesson(run(11)))
        // «Перезапуск» (новый объект журнала) и другой день — всё равно 0.
        val b = log()
        assertEquals(ReplayXp.Award(0, ReplayXp.Kind.Replay), b.finishLesson(run(9, LocalDate.of(2026, 12, 15))))
        // Дату телефона перевели назад — тоже 0.
        assertEquals(ReplayXp.Award(0, ReplayXp.Kind.Replay), b.finishLesson(run(9, LocalDate.of(2025, 1, 1))))
        // Повторная запись того же прохождения не даёт XP второй раз.
        assertEquals(30, b.finishLesson(run(9)).xp)
        assertEquals(30, b.summary("rsl").first().totalXp)
    }

    @Test fun simultaneousCompletionsAwardOnce() = runBlocking {
        val a = log()
        val awards = (0 until 6).map { i -> async { a.finishLesson(run(9 + i % 3, LocalDate.of(2026, 11, 29).plusDays(i / 3L))) } }.awaitAll()
        assertEquals(30, awards.sumOf { it.xp })
        assertEquals(1, awards.count { it.kind == ReplayXp.Kind.First })
    }

    @Test fun existingHistoryCountsAsCompleted() = runBlocking {
        // Прохождение «из старой версии»: запись уже есть, в том числе с XP за повтор по старым правилам.
        db.progressDao().insertRun(com.signora.app.data.db.LessonRunEntity(lessonId = "alphabet-01", language = "rsl", startedAtMs = 1, finishedAtMs = 2, xp = 15, correctFirstTry = 1, graded = 1))
        assertEquals(0, log().finishLesson(run(12)).xp)
        // Уже начисленный XP не отбирается.
        assertEquals(15, log().summary("rsl").first().totalXp)
    }
}
