package com.signora.app.domain.economy

import java.time.LocalDate

/*
 * Экономика XP: магазин и заморозка серии. Чистый Kotlin, покрыт тестами.
 *
 * XP один: заработанный опыт = сумма XP пройденных уроков (журнал lesson_runs).
 * Баланс для магазина = заработано − потрачено (журнал покупок). Второй «валюты» нет.
 */

enum class ShopCategory { StreakProtection, Mascot, Themes, Collection }

/** Куда надевается предмет. У каждого слота может быть надет один предмет. */
enum class Slot { ProfileTheme, AvatarFrame, Badge }

/** Как выглядит предмет. Только то, что действительно умеем рисовать. */
enum class ItemLook { Freeze, ThemeCocoa, ThemeApricot, ThemeNight, FrameCoral, FrameGold, FrameDouble, BadgeFlame, BadgeStar, BadgeHand }

data class ShopItem(
    val id: String,
    val category: ShopCategory,
    val price: Int,
    /** null = расходник (заморозка), не попадает в инвентарь. */
    val slot: Slot?,
    val look: ItemLook?,
    /** true = готовится: показываем «Скоро», купить нельзя. */
    val comingSoon: Boolean = false,
    val rare: Boolean = false,
)

object Shop {
    const val FREEZE_ID = "streak_freeze"
    const val FREEZE_PRICE = 200
    const val FREEZE_MAX = 2

    /**
     * Каталог. Цены сверены со скоростью заработка (см. README в дизайн-системе и отчёт):
     * сейчас урок «Буква А» даёт ~30 XP, полноценный урок из 10–12 заданий ~80–110 XP.
     * Заморозка ≈ 2 дня занятий, рамка/значок ≈ 1–2 дня, тема ≈ 3–5 дней.
     */
    val items: List<ShopItem> = listOf(
        ShopItem(FREEZE_ID, ShopCategory.StreakProtection, FREEZE_PRICE, null, ItemLook.Freeze),

        // Наряды для барса: нужны рисунки художника. Пока только «Скоро», купить нельзя.
        ShopItem("mascot_scarf_mint", ShopCategory.Mascot, 150, null, null, comingSoon = true),
        ShopItem("mascot_hat", ShopCategory.Mascot, 200, null, null, comingSoon = true),
        ShopItem("mascot_costume", ShopCategory.Mascot, 450, null, null, comingSoon = true, rare = true),
        ShopItem("mascot_sparkles", ShopCategory.Mascot, 350, null, null, comingSoon = true, rare = true),

        ShopItem("theme_cocoa", ShopCategory.Themes, 400, Slot.ProfileTheme, ItemLook.ThemeCocoa),
        ShopItem("theme_apricot", ShopCategory.Themes, 300, Slot.ProfileTheme, ItemLook.ThemeApricot),
        ShopItem("theme_night", ShopCategory.Themes, 500, Slot.ProfileTheme, ItemLook.ThemeNight, rare = true),
        ShopItem("cards_style", ShopCategory.Themes, 400, null, null, comingSoon = true),

        ShopItem("frame_coral", ShopCategory.Collection, 100, Slot.AvatarFrame, ItemLook.FrameCoral),
        ShopItem("frame_gold", ShopCategory.Collection, 200, Slot.AvatarFrame, ItemLook.FrameGold),
        ShopItem("frame_double", ShopCategory.Collection, 300, Slot.AvatarFrame, ItemLook.FrameDouble, rare = true),
        ShopItem("badge_flame", ShopCategory.Collection, 100, Slot.Badge, ItemLook.BadgeFlame),
        ShopItem("badge_star", ShopCategory.Collection, 150, Slot.Badge, ItemLook.BadgeStar),
        ShopItem("badge_hand", ShopCategory.Collection, 250, Slot.Badge, ItemLook.BadgeHand, rare = true),
        ShopItem("collection_awards", ShopCategory.Collection, 0, null, null, comingSoon = true),
    )

    fun item(id: String): ShopItem? = items.firstOrNull { it.id == id }
}

/** Что сейчас есть у ученика. */
data class Wallet(
    val earnedXp: Int = 0,
    val spentXp: Int = 0,
    val freezes: Int = 0,
    val owned: Set<String> = emptySet(),
    val equipped: Map<Slot, String> = emptyMap(),
) {
    val balance: Int get() = (earnedXp - spentXp).coerceAtLeast(0)
}

sealed interface PurchaseCheck {
    data object Ok : PurchaseCheck
    data object ComingSoon : PurchaseCheck
    data object AlreadyOwned : PurchaseCheck
    data object FreezeLimit : PurchaseCheck
    data class NotEnoughXp(val missing: Int) : PurchaseCheck
    data object UnknownItem : PurchaseCheck
}

object PurchaseRules {
    fun check(item: ShopItem?, wallet: Wallet): PurchaseCheck = when {
        item == null -> PurchaseCheck.UnknownItem
        item.comingSoon -> PurchaseCheck.ComingSoon
        item.id == Shop.FREEZE_ID && wallet.freezes >= Shop.FREEZE_MAX -> PurchaseCheck.FreezeLimit
        item.slot != null && item.id in wallet.owned -> PurchaseCheck.AlreadyOwned
        wallet.balance < item.price -> PurchaseCheck.NotEnoughXp(item.price - wallet.balance)
        else -> PurchaseCheck.Ok
    }
}

/**
 * Заморозка серии.
 *
 * Правила:
 * - день — календарный день в часовом поясе телефона;
 * - заморозка закрывает один пропущенный день, только если куплена не позже этого дня
 *   (купить «задним числом», чтобы вернуть уже сгоревшую серию, нельзя);
 * - если пропущено больше дней, чем есть заморозок, серия сгорает и заморозки НЕ тратятся;
 * - сегодняшний день никогда не замораживается: он ещё не закончился;
 * - если в день было занятие, заморозка не нужна.
 */
object StreakFreezeRules {
    /**
     * Какие дни заморозить сейчас.
     * [activeDays] — дни с пройденными уроками, [frozenDays] — уже замороженные,
     * [purchaseDays] — день покупки каждой заморозки (в т.ч. уже использованных).
     */
    fun daysToFreeze(
        activeDays: Set<LocalDate>,
        frozenDays: Set<LocalDate>,
        purchaseDays: List<LocalDate>,
        today: LocalDate,
    ): List<LocalDate> {
        val covered = activeDays + frozenDays
        val last = covered.filter { it < today }.maxOrNull() ?: return emptyList()
        val gap = generateSequence(last.plusDays(1)) { it.plusDays(1) }.takeWhile { it < today }.toList()
        if (gap.isEmpty()) return emptyList()
        var used = frozenDays.size
        val plan = mutableListOf<LocalDate>()
        for (day in gap) {
            val bought = purchaseDays.count { it <= day }
            if (bought - used <= 0) return emptyList()
            used++
            plan += day
        }
        return plan
    }

    /** Заморозок в запасе. */
    fun stock(purchased: Int, used: Int): Int = (purchased - used).coerceAtLeast(0)
}
