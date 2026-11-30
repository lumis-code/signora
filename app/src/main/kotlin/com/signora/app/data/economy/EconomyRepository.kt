package com.signora.app.data.economy

import androidx.room.withTransaction
import com.signora.app.data.db.EconomyDao
import com.signora.app.data.db.EquippedEntity
import com.signora.app.data.db.FreezeUseEntity
import com.signora.app.data.db.InventoryEntity
import com.signora.app.data.db.SignoraDatabase
import com.signora.app.data.db.XpSpendEntity
import com.signora.app.domain.economy.PurchaseCheck
import com.signora.app.domain.economy.PurchaseRules
import com.signora.app.domain.economy.Shop
import com.signora.app.domain.economy.ShopItem
import com.signora.app.domain.economy.Slot
import com.signora.app.domain.economy.StreakFreezeRules
import com.signora.app.domain.economy.Wallet
import com.signora.app.domain.progress.ProgressMath
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.time.LocalDate
import java.time.ZoneId

/**
 * Магазин, инвентарь и заморозки. Хранится в той же базе, что и прогресс (Room, на телефоне).
 * Баланс не хранится отдельным числом: он всегда считается как «заработано − потрачено»,
 * поэтому разойтись с прогрессом не может.
 *
 * Аккаунтов на сервере пока нет (вход локальный), поэтому покупки привязаны к этому телефону.
 * Когда появится Supabase, журнал xp_spends переносится как есть: purchaseId уникален.
 */
class EconomyRepository(
    private val db: SignoraDatabase,
    private val zone: () -> ZoneId = { ZoneId.systemDefault() },
    private val now: () -> Long = System::currentTimeMillis,
) {
    private val dao: EconomyDao get() = db.economyDao()
    private val mutex = Mutex()

    val wallet: Flow<Wallet> = combine(
        dao.earnedXp(),
        dao.spentXp(),
        combine(dao.countBought(Shop.FREEZE_ID), dao.freezeUses()) { bought, uses -> StreakFreezeRules.stock(bought, uses.size) },
        dao.inventory(),
        dao.equipped(),
    ) { earned, spent, freezes, inventory, equipped ->
        Wallet(
            earnedXp = earned,
            spentXp = spent,
            freezes = freezes,
            owned = inventory.map { it.itemId }.toSet(),
            equipped = equipped.mapNotNull { e -> Slot.entries.firstOrNull { it.name == e.slot }?.let { it to e.itemId } }.toMap(),
        )
    }

    /**
     * Кошелёк, который всегда уже прочитан: экраны берут текущее значение сразу,
     * без мигания «0 XP» → «396 XP» при каждом открытии.
     */
    // lazy: фоновая подписка на кошелёк запускается только когда экран её запросил
    // (иначе каждый экземпляр, например в тестах, держал бы запрос к базе после её закрытия).
    val walletState: StateFlow<Wallet> by lazy { wallet.stateIn(CoroutineScope(SupervisorJob() + Dispatchers.Default), SharingStarted.Eagerly, Wallet()) }

    /** Дни, закрытые заморозкой (для подсчёта серии). */
    val frozenDays: Flow<Set<LocalDate>> = dao.freezeUses().map { list -> list.map { LocalDate.parse(it.day) }.toSet() }

    /** Заморозки, о которых ученику ещё не сказали. */
    val unnoticedFreezes: Flow<List<LocalDate>> =
        dao.freezeUses().map { list -> list.filterNot { it.noticed }.map { LocalDate.parse(it.day) } }

    sealed interface PurchaseResult {
        data class Done(val item: ShopItem) : PurchaseResult
        data class Refused(val reason: PurchaseCheck) : PurchaseResult
    }

    /**
     * Купить предмет. [purchaseId] создаётся один раз, когда ученик открыл подтверждение:
     * повторное нажатие или повторная отправка с тем же id ничего не спишут второй раз.
     * Всё проверяется и пишется в одной транзакции.
     */
    suspend fun purchase(itemId: String, purchaseId: String): PurchaseResult = mutex.withLock {
        db.withTransaction {
            val item = Shop.item(itemId) ?: return@withTransaction PurchaseResult.Refused(PurchaseCheck.UnknownItem)
            if (dao.purchaseExists(purchaseId) > 0) return@withTransaction PurchaseResult.Done(item)
            val uses = dao.freezeUsesNow().size
            val wallet = Wallet(
                earnedXp = dao.earnedXpNow(),
                spentXp = dao.spentXpNow(),
                freezes = StreakFreezeRules.stock(dao.purchaseDays(Shop.FREEZE_ID).size, uses),
                owned = if (dao.owns(itemId) > 0) setOf(itemId) else emptySet(),
            )
            val check = PurchaseRules.check(item, wallet)
            if (check != PurchaseCheck.Ok) return@withTransaction PurchaseResult.Refused(check)
            val t = now()
            dao.insertSpend(XpSpendEntity(purchaseId, item.id, item.price, t, ProgressMath.day(t, zone()).toString()))
            if (item.slot != null) dao.insertInventory(InventoryEntity(item.id, purchaseId, t))
            PurchaseResult.Done(item)
        }
    }

    /** Надеть купленный предмет (только из инвентаря). */
    suspend fun equip(item: ShopItem) {
        val slot = item.slot ?: return
        mutex.withLock {
            db.withTransaction { if (dao.owns(item.id) > 0) dao.equip(EquippedEntity(slot.name, item.id)) }
        }
    }

    suspend fun unequip(slot: Slot) = mutex.withLock { dao.unequip(slot.name) }

    /**
     * Проверить пропущенные дни и при необходимости потратить заморозки.
     * Вызывается при запуске и при возвращении в приложение. Повторный вызов безопасен:
     * день — ключ записи, одну дату нельзя заморозить дважды.
     */
    suspend fun settleStreak(): List<LocalDate> = mutex.withLock {
        db.withTransaction {
            val z = zone()
            val today = ProgressMath.day(now(), z)
            val active = dao.runFinishTimes().map { ProgressMath.day(it, z) }.toSet()
            val frozen = dao.freezeUsesNow().map { LocalDate.parse(it.day) }.toSet()
            val bought = dao.purchaseDays(Shop.FREEZE_ID).map { LocalDate.parse(it) }
            val plan = StreakFreezeRules.daysToFreeze(active, frozen, bought, today)
            plan.forEach { dao.insertFreezeUse(FreezeUseEntity(it.toString(), now())) }
            plan
        }
    }

    suspend fun markFreezesNoticed() = dao.markFreezesNoticed()
}
