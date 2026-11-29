package com.signora.app

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.signora.app.data.db.SignoraDatabase
import com.signora.app.data.progress.RoomAttemptLog
import com.signora.app.domain.progress.LessonRun
import com.signora.app.domain.session.ReplayXp
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.time.LocalDate
import java.time.ZoneId

/** Повторы урока: 100% → 50% → 0 в тот же день, и «новый журнал» (перезапуск) этого не сбрасывает. */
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

    private fun run(hour: Int): LessonRun {
        val t = LocalDate.of(2026, 11, 29).atTime(hour, 0).atZone(zone).toInstant().toEpochMilli()
        return LessonRun("alphabet-01", "rsl", t - 60_000, t, 30, 2, 2)
    }

    @Test fun replaysGiveHalfThenNothingEvenAfterRestart() = runBlocking {
        val a = log()
        assertEquals(ReplayXp.Award(30, ReplayXp.Kind.First), a.finishLesson(run(9)))
        assertEquals(ReplayXp.Award(15, ReplayXp.Kind.Replay), a.finishLesson(run(10)))
        // «Перезапуск»: новый объект журнала над той же базой.
        val b = log()
        assertEquals(ReplayXp.Award(0, ReplayXp.Kind.NoReward), b.finishLesson(run(11)))
        // Повторная запись того же прохождения не даёт XP второй раз.
        assertEquals(15, b.finishLesson(run(10)).xp)
        assertEquals(45, b.summary("rsl").first().totalXp)
    }
}
