package com.signora.app

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.signora.app.data.achievements.AchievementRepository
import com.signora.app.data.content.ContentRepository
import com.signora.app.data.content.LocalCourseCatalog
import com.signora.app.data.db.LessonRunEntity
import com.signora.app.data.db.SignoraDatabase
import com.signora.app.data.economy.EconomyRepository
import com.signora.app.domain.economy.Shop
import com.signora.app.domain.model.Course
import com.signora.app.domain.model.CourseModule
import com.signora.app.domain.model.Lesson
import com.signora.app.domain.model.LessonRef
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.time.LocalDate
import java.time.ZoneId

/** Достижения на настоящей базе Room (в памяти): открытие, награда, один раз, перезапуск. */
@RunWith(AndroidJUnit4::class)
class AchievementRepositoryTest {
    private val zone = ZoneId.of("Asia/Almaty")
    private val ctx = InstrumentationRegistry.getInstrumentation().targetContext
    private lateinit var db: SignoraDatabase
    private var nowMs = at(LocalDate.of(2026, 11, 20))

    private fun at(d: LocalDate, hour: Int = 12) = d.atTime(hour, 0).atZone(zone).toInstant().toEpochMilli()

    /** Курс с главой «Алфавит» из 33 уровней; настоящий урок — только первый. */
    private val content = object : ContentRepository {
        val alphabet = listOf("alphabet-01") + (2..33).map { "alphabet-letter-%02d".format(it) }
        override suspend fun course(language: String): Course? = if (language != "rsl") null else Course(
            id = "rsl", language = "rsl", title = "РЖЯ", mock = true,
            modules = listOf(CourseModule("alphabet", "Алфавит", "", emptyList(), emptySet(), alphabet.map { LessonRef(it, it) }, stub = false)),
        )
        override suspend fun availableLessonIds(language: String) = setOf("alphabet-01")
        override suspend fun lesson(id: String): Lesson? = null
        override suspend fun realLessonIds() = setOf("alphabet-01")
    }

    private fun repo() = AchievementRepository(db, content, LocalCourseCatalog(content), zone = { zone }, now = { nowMs })
    private fun economy() = EconomyRepository(db, zone = { zone }, now = { nowMs })

    private suspend fun lesson(d: LocalDate, hour: Int = 12, xp: Int = 30, id: String = "alphabet-01", correct: Int = 1, graded: Int = 1) {
        val t = at(d, hour)
        db.progressDao().insertRun(LessonRunEntity(lessonId = id, language = "rsl", startedAtMs = t - 60_000, finishedAtMs = t, xp = xp, correctFirstTry = correct, graded = graded))
    }

    @Before fun setUp() { db = SignoraDatabase.inMemory(ctx) }
    @After fun tearDown() = db.close()

    @Test fun firstLessonUnlocksSeveralAndRewardsOnce() = runBlocking {
        lesson(LocalDate.of(2026, 11, 20))
        val got = repo().evaluate().map { it.id }.toSet()
        assertEquals(setOf("first_steps", "first_day", "perfectionist"), got)
        // Награда: 25 + 25 + 50 = 100 XP к заработанному и к балансу.
        val w = economy().wallet.first()
        assertEquals(30 + 100, w.earnedXp)
        assertEquals(130, w.balance)
        // Повторная проверка, в том числе «после перезапуска» (новый объект), ничего не добавляет.
        assertTrue(repo().evaluate().isEmpty())
        assertTrue(repo().evaluate().isEmpty())
        assertEquals(130, economy().wallet.first().earnedXp)
    }

    @Test fun concurrentEvaluationsGrantOnce() = runBlocking {
        lesson(LocalDate.of(2026, 11, 20))
        val r = repo()
        val results = (1..4).map { async { r.evaluate() } }.awaitAll()
        assertEquals(3, results.sumOf { it.size })
        assertEquals(3, db.achievementDao().allNow().size)
    }

    @Test fun achievementXpDoesNotTriggerXpAchievements() = runBlocking {
        // 90 XP за уроки + 100 XP наград = 190 «заработано», но «Первая награда» (100 XP за уроки) не открывается.
        lesson(LocalDate.of(2026, 11, 20), xp = 90)
        repo().evaluate()
        assertEquals(190, economy().wallet.first().earnedXp)
        assertFalse(db.achievementDao().allNow().any { it.id == "xp_100" })
        lesson(LocalDate.of(2026, 11, 20), hour = 15, xp = 10)
        assertTrue(repo().evaluate().any { it.id == "xp_100" })
    }

    @Test fun spendingDoesNotReduceAchievementProgress() = runBlocking {
        lesson(LocalDate.of(2026, 11, 19), xp = 520)
        repo().evaluate()
        val before = repo().state.first().items.first { it.def.id == "xp_500" }
        assertTrue(before.unlocked)
        economy().purchase(Shop.FREEZE_ID, "p1")
        economy().purchase(Shop.FREEZE_ID, "p2")
        val after = repo().state.first()
        assertTrue(after.items.first { it.def.id == "xp_500" }.unlocked)
        assertEquals(after.items.first { it.def.id == "xp_1000" }.progress, 520)
        assertTrue(repo().evaluate().isEmpty())
    }

    @Test fun progressAndQueue() = runBlocking {
        lesson(LocalDate.of(2026, 11, 20))
        val r = repo()
        val st = r.state.first()
        val letters = st.items.first { it.def.id == "first_five" }
        assertEquals(1, letters.progress); assertEquals(5, letters.target); assertFalse(letters.unlocked)
        val alphabet = st.items.first { it.def.id == "alphabet_explorer" }
        assertEquals(33, alphabet.target)
        r.evaluate()
        assertEquals(3, r.unnoticed.first().size)
        r.markNoticed(listOf("first_steps"))
        assertEquals(listOf("first_day", "perfectionist").toSet(), r.unnoticed.first().map { it.id }.toSet())
        assertEquals(100, r.state.first().rewardXp)
    }

    @Test fun demoAndReviewRunsDoNotCount() = runBlocking {
        lesson(LocalDate.of(2026, 11, 20), id = "alphabet-02")
        lesson(LocalDate.of(2026, 11, 20), hour = 13, id = "alphabet-01~review")
        assertTrue(repo().evaluate().none { it.id == "first_steps" })
    }
}
