package com.signora.app.domain.economy

import com.signora.app.domain.progress.ProgressMath
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZoneOffset

class StreakFreezeTest {
    private val today = LocalDate.of(2026, 11, 29)
    private fun d(daysAgo: Long) = today.minusDays(daysAgo)

    @Test
    fun `пропущен один день и есть заморозка - она тратится`() {
        val plan = StreakFreezeRules.daysToFreeze(setOf(d(2), d(3)), emptySet(), listOf(d(5)), today)
        assertEquals(listOf(d(1)), plan)
    }

    @Test
    fun `занимался вчера - заморозка не нужна`() {
        assertTrue(StreakFreezeRules.daysToFreeze(setOf(d(1)), emptySet(), listOf(d(5)), today).isEmpty())
    }

    @Test
    fun `сегодня не замораживается, даже если сегодня ещё не занимался`() {
        val plan = StreakFreezeRules.daysToFreeze(setOf(d(1)), emptySet(), listOf(d(3), d(3)), today)
        assertTrue(plan.isEmpty())
    }

    @Test
    fun `нет заморозки - серия сгорает, ничего не тратится`() {
        assertTrue(StreakFreezeRules.daysToFreeze(setOf(d(2)), emptySet(), emptyList(), today).isEmpty())
    }

    @Test
    fun `два пропуска и одна заморозка - не тратится, серия сгорает`() {
        assertTrue(StreakFreezeRules.daysToFreeze(setOf(d(3)), emptySet(), listOf(d(10)), today).isEmpty())
    }

    @Test
    fun `два пропуска и две заморозки - тратятся обе`() {
        val plan = StreakFreezeRules.daysToFreeze(setOf(d(3)), emptySet(), listOf(d(10), d(10)), today)
        assertEquals(listOf(d(2), d(1)), plan)
    }

    @Test
    fun `заморозка, купленная после пропуска, не спасает задним числом`() {
        // Пропущены позавчера и вчера, заморозки купили только вчера: позавчерашний день не закрыть.
        val plan = StreakFreezeRules.daysToFreeze(setOf(d(3)), emptySet(), listOf(d(1), d(1)), today)
        assertTrue(plan.isEmpty())
    }

    @Test
    fun `купленная в сам пропущенный день заморозка срабатывает`() {
        val plan = StreakFreezeRules.daysToFreeze(setOf(d(2)), emptySet(), listOf(d(1)), today)
        assertEquals(listOf(d(1)), plan)
    }

    @Test
    fun `повторный запуск не тратит заморозку второй раз`() {
        val first = StreakFreezeRules.daysToFreeze(setOf(d(2)), emptySet(), listOf(d(5), d(5)), today)
        val second = StreakFreezeRules.daysToFreeze(setOf(d(2)), first.toSet(), listOf(d(5), d(5)), today)
        assertEquals(listOf(d(1)), first)
        assertTrue(second.isEmpty())
    }

    @Test
    fun `использованная раньше заморозка не считается в запасе`() {
        // Одна заморозка куплена и уже потрачена на d(5); новый пропуск d(1) закрыть нечем.
        val plan = StreakFreezeRules.daysToFreeze(setOf(d(6), d(4), d(3), d(2)), setOf(d(5)), listOf(d(8)), today)
        assertTrue(plan.isEmpty())
    }

    @Test
    fun `без серии заморозка не тратится`() {
        assertTrue(StreakFreezeRules.daysToFreeze(emptySet(), emptySet(), listOf(d(3)), today).isEmpty())
    }

    @Test
    fun `замороженный день держит серию, но не прибавляет к ней`() {
        val zone = ZoneOffset.UTC
        fun at(day: LocalDate) = day.atTime(12, 0).toInstant(zone).toEpochMilli()
        val runs = listOf(at(d(3)), at(d(2)), at(today))
        assertEquals(1, ProgressMath.streakDays(runs, today, zone))
        assertEquals(3, ProgressMath.streakDays(runs, today, zone, frozenDays = setOf(d(1))))
    }

    @Test
    fun `граница дня - по часовому поясу телефона`() {
        // 23:30 по Алматы (UTC+5) — это ещё «вчера» для телефона, хотя по UTC уже 18:30 того же дня.
        val almaty = ZoneId.of("Asia/Almaty")
        val late = d(1).atTime(23, 30).atZone(almaty).toInstant().toEpochMilli()
        assertEquals(d(1), ProgressMath.day(late, almaty))
        assertEquals(1, ProgressMath.streakDays(listOf(late), today, almaty))
    }
}

class PurchaseRulesTest {
    private val freeze = Shop.item(Shop.FREEZE_ID)!!
    private val frame = Shop.item("frame_coral")!!

    @Test
    fun `не хватает XP`() {
        val r = PurchaseRules.check(freeze, Wallet(earnedXp = 150))
        assertEquals(PurchaseCheck.NotEnoughXp(50), r)
    }

    @Test
    fun `потраченное вычитается из баланса и баланс не бывает отрицательным`() {
        assertEquals(50, Wallet(earnedXp = 250, spentXp = 200).balance)
        assertEquals(0, Wallet(earnedXp = 100, spentXp = 200).balance)
        assertEquals(PurchaseCheck.NotEnoughXp(150), PurchaseRules.check(freeze, Wallet(earnedXp = 250, spentXp = 200)))
    }

    @Test
    fun `больше двух заморозок нельзя`() {
        assertEquals(PurchaseCheck.Ok, PurchaseRules.check(freeze, Wallet(earnedXp = 1000, freezes = 1)))
        assertEquals(PurchaseCheck.FreezeLimit, PurchaseRules.check(freeze, Wallet(earnedXp = 1000, freezes = 2)))
    }

    @Test
    fun `купленный предмет второй раз не купить`() {
        assertEquals(PurchaseCheck.AlreadyOwned, PurchaseRules.check(frame, Wallet(earnedXp = 1000, owned = setOf(frame.id))))
    }

    @Test
    fun `предмет «скоро» купить нельзя`() {
        val soon = Shop.items.first { it.comingSoon }
        assertEquals(PurchaseCheck.ComingSoon, PurchaseRules.check(soon, Wallet(earnedXp = 10_000)))
    }

    @Test
    fun `в магазине нет уроков и глав, цены в разумных пределах`() {
        Shop.items.filterNot { it.comingSoon }.forEach {
            assertTrue(it.id, it.price in 100..500)
        }
        assertEquals(200, freeze.price)
    }
}
