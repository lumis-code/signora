package com.signora.app

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.signora.app.data.db.LessonRunEntity
import com.signora.app.data.db.SignoraDatabase
import com.signora.app.data.economy.EconomyRepository
import com.signora.app.data.economy.EconomyRepository.PurchaseResult
import com.signora.app.domain.economy.PurchaseCheck
import com.signora.app.domain.economy.Shop
import com.signora.app.domain.economy.Slot
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.time.LocalDate
import java.time.ZoneId

/** Магазин и заморозки на настоящей базе Room (в памяти). Время подменяем. */
@RunWith(AndroidJUnit4::class)
class EconomyRepositoryTest {
    private val zone = ZoneId.of("Asia/Almaty")
    private var nowMs = at(LocalDate.of(2026, 11, 20))
    private lateinit var db: SignoraDatabase
    private lateinit var economy: EconomyRepository

    private fun at(day: LocalDate, hour: Int = 12) = day.atTime(hour, 0).atZone(zone).toInstant().toEpochMilli()

    @Before fun setUp() {
        db = SignoraDatabase.inMemory(InstrumentationRegistry.getInstrumentation().targetContext)
        economy = EconomyRepository(db, zone = { zone }, now = { nowMs })
    }

    @After fun tearDown() = db.close()

    private suspend fun lesson(day: LocalDate, xp: Int = 100) {
        val t = at(day)
        db.progressDao().insertRun(LessonRunEntity(lessonId = "alphabet-01", language = "rsl", startedAtMs = t - 60_000, finishedAtMs = t, xp = xp, correctFirstTry = 1, graded = 1))
    }

    @Test fun purchaseSpendsXpOnceEvenIfSentTwice() = runBlocking {
        lesson(LocalDate.of(2026, 11, 19), xp = 300)
        val id = "p-1"
        val results = (1..3).map { async { economy.purchase(Shop.FREEZE_ID, id) } }.awaitAll()
        assertTrue(results.all { it is PurchaseResult.Done })
        val w = economy.wallet.first()
        assertEquals(200, w.spentXp)
        assertEquals(100, w.balance)
        assertEquals(1, w.freezes)
    }

    @Test fun notEnoughXpIsRefused() = runBlocking {
        lesson(LocalDate.of(2026, 11, 19), xp = 150)
        val r = economy.purchase(Shop.FREEZE_ID, "p-1")
        assertEquals(PurchaseResult.Refused(PurchaseCheck.NotEnoughXp(50)), r)
        assertEquals(0, economy.wallet.first().spentXp)
    }

    @Test fun freezeLimitIsTwo() = runBlocking {
        lesson(LocalDate.of(2026, 11, 19), xp = 1000)
        assertTrue(economy.purchase(Shop.FREEZE_ID, "a") is PurchaseResult.Done)
        assertTrue(economy.purchase(Shop.FREEZE_ID, "b") is PurchaseResult.Done)
        assertEquals(PurchaseResult.Refused(PurchaseCheck.FreezeLimit), economy.purchase(Shop.FREEZE_ID, "c"))
        assertEquals(2, economy.wallet.first().freezes)
        assertEquals(400, economy.wallet.first().spentXp)
    }

    @Test fun cosmeticIsKeptAndCanBeEquippedButNotBoughtTwice() = runBlocking {
        lesson(LocalDate.of(2026, 11, 19), xp = 500)
        val frame = Shop.item("frame_gold")!!
        assertTrue(economy.purchase(frame.id, "a") is PurchaseResult.Done)
        assertEquals(PurchaseResult.Refused(PurchaseCheck.AlreadyOwned), economy.purchase(frame.id, "b"))
        economy.equip(frame)
        val w = economy.wallet.first()
        assertTrue(frame.id in w.owned)
        assertEquals(frame.id, w.equipped[Slot.AvatarFrame])
        assertEquals(300, w.balance)
    }

    @Test fun equipRequiresOwnership() = runBlocking {
        economy.equip(Shop.item("theme_cocoa")!!)
        assertTrue(economy.wallet.first().equipped.isEmpty())
    }

    @Test fun missedDayUsesFreezeOnceAcrossRestarts() = runBlocking {
        lesson(LocalDate.of(2026, 11, 18), xp = 300)
        nowMs = at(LocalDate.of(2026, 11, 18), 20)
        economy.purchase(Shop.FREEZE_ID, "a")
        // 19-го не занимались, открыли приложение 20-го (два раза подряд).
        nowMs = at(LocalDate.of(2026, 11, 20), 9)
        assertEquals(listOf(LocalDate.of(2026, 11, 19)), economy.settleStreak())
        assertTrue(economy.settleStreak().isEmpty())
        assertEquals(0, economy.wallet.first().freezes)
        assertEquals(setOf(LocalDate.of(2026, 11, 19)), economy.frozenDays.first())
        assertEquals(listOf(LocalDate.of(2026, 11, 19)), economy.unnoticedFreezes.first())
        economy.markFreezesNoticed()
        assertTrue(economy.unnoticedFreezes.first().isEmpty())
    }

    @Test fun severalMissedDaysWithOneFreezeBreakStreakWithoutSpending() = runBlocking {
        lesson(LocalDate.of(2026, 11, 15), xp = 300)
        nowMs = at(LocalDate.of(2026, 11, 15), 20)
        economy.purchase(Shop.FREEZE_ID, "a")
        nowMs = at(LocalDate.of(2026, 11, 20))
        assertTrue(economy.settleStreak().isEmpty())
        assertEquals(1, economy.wallet.first().freezes)
    }

    @Test fun studyingTodayKeepsFreeze() = runBlocking {
        lesson(LocalDate.of(2026, 11, 19), xp = 300)
        economy.purchase(Shop.FREEZE_ID, "a")
        lesson(LocalDate.of(2026, 11, 20))
        assertTrue(economy.settleStreak().isEmpty())
        assertEquals(1, economy.wallet.first().freezes)
    }

    @Test fun sameLessonRunIsStoredOnce() = runBlocking {
        lesson(LocalDate.of(2026, 11, 19), xp = 100)
        lesson(LocalDate.of(2026, 11, 19), xp = 100)
        assertEquals(100, economy.wallet.first().earnedXp)
    }
}
