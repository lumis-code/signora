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
import com.signora.app.domain.model.LetterRef
import com.signora.app.domain.model.Exercise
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

    /**
     * Курс как в приложении: глава «Алфавит» из 11 уровней по 3 буквы, один урок на уровень
     * (уровень 1 = alphabet-01). Учебный материал есть только для «А». У букв — старые id
     * уроков отдельных букв (версия, где у каждой буквы был свой урок).
     */
    private val content = object : ContentRepository {
        val chars = "АБВГДЕЁЖЗИЙКЛМНОПРСТУФХЦЧШЩЪЫЬЭЮЯ".map { it.toString() }
        val levels = (0 until 11).map { n ->
            val id = if (n == 0) "alphabet-01" else "alphabet-level-%02d".format(n + 1)
            LessonRef(id, id, letters = chars.subList(n * 3, n * 3 + 3).map { c ->
                LetterRef(c, "sign_$c", if (c == "А") "alphabet-01" else "alphabet-letter-$c")
            })
        }
        override suspend fun course(language: String): Course? = if (language != "rsl") null else Course(
            id = "rsl", language = "rsl", title = "РЖЯ", mock = true,
            modules = listOf(CourseModule("alphabet", "Алфавит", "", emptyList(), emptySet(), levels, stub = false)),
        )
        override suspend fun availableLessonIds(language: String) = setOf("alphabet-01")
        override suspend fun lesson(id: String): Lesson? = if (id != "alphabet-01") null else Lesson(
            "alphabet-01", "А", "rsl", mock = false,
            exercises = listOf(Exercise.Recognize("sign_А", "placeholder", listOf("А", "Б", "В"), "А", null)),
        )
        override suspend fun realLessonIds() = setOf("alphabet-01")
        override suspend fun materialSignIds() = setOf("sign_А")
    }

    private fun repo() = AchievementRepository(db, content, LocalCourseCatalog(content), zone = { zone }, now = { nowMs })
    private fun economy() = EconomyRepository(db, zone = { zone }, now = { nowMs })

    private suspend fun lesson(d: LocalDate, hour: Int = 12, xp: Int = 30, id: String = "alphabet-01", correct: Int = 1, graded: Int = 1) {
        val t = at(d, hour)
        db.progressDao().insertRun(LessonRunEntity(lessonId = id, language = "rsl", startedAtMs = t - 60_000, finishedAtMs = t, xp = xp, correctFirstTry = correct, graded = graded))
    }

    @Before fun setUp() { db = SignoraDatabase.inMemory(ctx) }
    @After fun tearDown() = db.close()

    @Test fun firstLessonUnlocksFirstStepsAndRewardsOnce() = runBlocking {
        lesson(LocalDate.of(2026, 11, 20))
        val got = repo().evaluate().map { it.id }.toSet()
        // Одно проверенное задание — не «идеальный урок»; дневная цель (10 мин) не выполнена.
        assertEquals(setOf("first_steps"), got)
        val w = economy().wallet.first()
        assertEquals(30 + 25, w.earnedXp)
        assertEquals(55, w.balance)
        // Повторная проверка, в том числе «после перезапуска» (новый объект), ничего не добавляет.
        assertTrue(repo().evaluate().isEmpty())
        assertTrue(repo().evaluate().isEmpty())
        assertEquals(55, economy().wallet.first().earnedXp)
    }

    @Test fun replayingOneLessonDoesNotFarmAchievements() = runBlocking {
        lesson(LocalDate.of(2026, 10, 31), xp = 30, correct = 3, graded = 3)
        repeat(60) { i -> lesson(LocalDate.of(2026, 11, 1).plusDays(i / 10L), hour = 8 + i % 10, xp = 0, correct = 3, graded = 3) }
        val got = repo().evaluate().map { it.id }.toSet()
        listOf("getting_started", "dedicated_learner", "knowledge_seeker", "learning_enthusiast", "first_five", "sharp_memory", "consistent_practice")
            .forEach { assertFalse(it, it in got) }
        val st = repo().state.first()
        assertEquals(1, st.items.first { it.def.id == "getting_started" }.progress)
        assertEquals(1, st.items.first { it.def.id == "first_five" }.progress)
    }

    @Test fun existingUnlockedAchievementsStayUnlocked() = runBlocking {
        // Достижение, полученное по старым правилам (до обновления), не отбирается и не дублируется.
        db.achievementDao().insert(com.signora.app.data.db.AchievementEntity("getting_started", 1, 50))
        lesson(LocalDate.of(2026, 11, 20))
        repo().evaluate()
        assertTrue(repo().state.first().items.first { it.def.id == "getting_started" }.unlocked)
        assertEquals(1, db.achievementDao().allNow().count { it.id == "getting_started" })
    }

    @Test fun concurrentEvaluationsGrantOnce() = runBlocking {
        lesson(LocalDate.of(2026, 11, 20))
        val r = repo()
        val results = (1..4).map { async { r.evaluate() } }.awaitAll()
        assertEquals(1, results.sumOf { it.size })
        assertEquals(1, db.achievementDao().allNow().size)
    }

    @Test fun achievementXpDoesNotTriggerXpAchievements() = runBlocking {
        // 90 XP за уроки + 25 XP награды = 115 «заработано», но «Первая награда» (100 XP за уроки) не открывается.
        lesson(LocalDate.of(2026, 11, 20), xp = 90)
        repo().evaluate()
        assertEquals(115, economy().wallet.first().earnedXp)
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
        assertEquals(listOf("first_steps"), r.unnoticed.first().map { it.id })
        r.markNoticed(listOf("first_steps"))
        assertTrue(r.unnoticed.first().isEmpty())
        assertEquals(25, r.state.first().rewardXp)
    }

    @Test fun legacyLetterLessonCountsForLevelButNotAsLearnedLetter() = runBlocking {
        // Старый урок буквы «Б» (по шаблону): засчитан уровню 1 как урок («Первые шаги»),
        // но буква не «выучена» — материала для Б нет, и «А» он тоже не учит.
        lesson(LocalDate.of(2026, 11, 20), id = "alphabet-letter-Б")
        assertEquals(setOf("first_steps"), repo().evaluate().map { it.id }.toSet())
        val st = repo().state.first()
        assertEquals(0, st.items.first { it.def.id == "first_five" }.progress)
        assertEquals(0, st.items.first { it.def.id == "alphabet_explorer" }.progress)
    }

    @Test fun legacyLetterLessonsCountAsTheirLevelsNotAsSeparateLessons() = runBlocking {
        // Уровень 1 + 4 старых урока букв (Б, В — уровень 1; Г, Д — уровень 2) = 2 урока, а не 5.
        lesson(LocalDate.of(2026, 11, 20))
        listOf("Б", "В", "Г", "Д").forEachIndexed { i, c -> lesson(LocalDate.of(2026, 11, 20), hour = 13 + i, id = "alphabet-letter-$c") }
        val got = repo().evaluate().map { it.id }.toSet()
        assertTrue("first_steps" in got)
        assertFalse("getting_started" in got)
        val st = repo().state.first()
        assertEquals(2, st.items.first { it.def.id == "getting_started" }.progress)
        assertEquals(1, st.items.first { it.def.id == "first_five" }.progress)
    }

    @Test fun demoAndReviewRunsDoNotCount() = runBlocking {
        lesson(LocalDate.of(2026, 11, 20), id = "alphabet-02")
        lesson(LocalDate.of(2026, 11, 20), hour = 13, id = "alphabet-01~review")
        assertTrue(repo().evaluate().none { it.id == "first_steps" })
    }
}
