package com.signora.app.ui.shop

import com.signora.app.R
import androidx.compose.ui.res.stringResource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import com.signora.app.AppContainer
import com.signora.app.data.economy.EconomyRepository
import com.signora.app.domain.economy.PurchaseCheck
import com.signora.app.domain.economy.PurchaseRules
import com.signora.app.domain.economy.Shop
import com.signora.app.domain.economy.ShopCategory
import com.signora.app.domain.economy.ShopItem
import com.signora.app.domain.economy.Wallet
import com.signora.app.ui.designsystem.ContentWidth
import com.signora.app.ui.designsystem.PrimaryButton
import com.signora.app.ui.designsystem.QuietButton
import com.signora.app.ui.designsystem.SecondaryButton
import com.signora.app.ui.designsystem.SignifyCard
import com.signora.app.ui.designsystem.StatusBadge
import com.signora.app.ui.simpleFactory
import com.signora.app.ui.theme.SignifyTheme
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.util.UUID

/** Магазин: тратим заработанные XP. Уроки и главы за XP не продаются. */
class ShopViewModel(private val economy: EconomyRepository) : ViewModel() {
    val wallet: StateFlow<Wallet?> = economy.wallet.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    /** Открытое подтверждение покупки. purchaseId создаётся здесь один раз. */
    data class Pending(val item: ShopItem, val purchaseId: String, val busy: Boolean = false)

    private val _pending = MutableStateFlow<Pending?>(null)
    val pending: StateFlow<Pending?> = _pending

    /** Итог покупки: текст собирается на экране (на языке интерфейса). */
    sealed interface Message {
        data class Bought(val item: ShopItem) : Message
        data class Refused(val reason: PurchaseCheck) : Message
    }

    private val _message = MutableStateFlow<Message?>(null)
    val message: StateFlow<Message?> = _message

    fun ask(item: ShopItem) {
        if (_pending.value != null) return
        _pending.value = Pending(item, UUID.randomUUID().toString())
    }

    fun cancel() {
        if (_pending.value?.busy == true) return
        _pending.value = null
    }

    fun confirm() {
        val p = _pending.value ?: return
        if (p.busy) return // двойное нажатие «Купить»
        _pending.value = p.copy(busy = true)
        viewModelScope.launch {
            val result = economy.purchase(p.item.id, p.purchaseId)
            _message.value = when (result) {
                is EconomyRepository.PurchaseResult.Done -> Message.Bought(p.item)
                is EconomyRepository.PurchaseResult.Refused -> Message.Refused(result.reason)
            }
            _pending.value = null
        }
    }

    fun equip(item: ShopItem) = viewModelScope.launch { economy.equip(item) }
    fun unequip(item: ShopItem) = viewModelScope.launch { item.slot?.let { economy.unequip(it) } }
    fun dismissMessage() { _message.value = null }
}

@Composable
fun messageText(m: ShopViewModel.Message): String = when (m) {
    is ShopViewModel.Message.Bought ->
        if (m.item.slot != null) stringResource(R.string.shop_bought_cosmetic, m.item.title()) else stringResource(R.string.shop_bought_freeze, m.item.title())
    is ShopViewModel.Message.Refused -> when (val r = m.reason) {
        is PurchaseCheck.NotEnoughXp -> stringResource(R.string.shop_refused_xp, r.missing)
        PurchaseCheck.FreezeLimit -> stringResource(R.string.shop_refused_limit, Shop.FREEZE_MAX)
        PurchaseCheck.AlreadyOwned -> stringResource(R.string.shop_refused_owned)
        PurchaseCheck.ComingSoon -> stringResource(R.string.shop_refused_soon)
        PurchaseCheck.UnknownItem -> stringResource(R.string.shop_refused_unknown)
        PurchaseCheck.Ok -> ""
    }
}

@Composable
fun ShopScreen(container: AppContainer, onBack: () -> Unit) {
    val vm: ShopViewModel = viewModel(factory = simpleFactory { ShopViewModel(container.economy) })
    val wallet by vm.wallet.collectAsStateWithLifecycle()
    val pending by vm.pending.collectAsStateWithLifecycle()
    val message by vm.message.collectAsStateWithLifecycle()
    ContentWidth {
        Column(Modifier.fillMaxSize()) {
            Row(Modifier.fillMaxWidth().padding(4.dp), verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.action_back)) }
                Text(stringResource(R.string.shop), style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f).semantics { heading() })
            }
            val w = wallet ?: return@Column
            LazyColumn(
                contentPadding = PaddingValues(start = SignifyTheme.spacing.md, end = SignifyTheme.spacing.md, bottom = SignifyTheme.spacing.xl),
                verticalArrangement = Arrangement.spacedBy(SignifyTheme.spacing.sm),
            ) {
                item(key = "balance") { BalanceCard(w) }
                ShopCategory.entries.forEach { category ->
                    item(key = "h-${category.name}") {
                        Column(Modifier.padding(top = SignifyTheme.spacing.md, bottom = 2.dp)) {
                            Text(category.title(), style = MaterialTheme.typography.titleLarge, modifier = Modifier.semantics { heading() })
                            Text(category.subtitle(), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                    items(Shop.items.filter { it.category == category }, key = { it.id }) { item ->
                        ItemRow(item, w, onBuy = { vm.ask(item) }, onEquip = { vm.equip(item) }, onUnequip = { vm.unequip(item) })
                    }
                }
            }
        }
    }
    pending?.let { p -> ConfirmDialog(p, wallet, onConfirm = vm::confirm, onCancel = vm::cancel) }
    message?.let { m -> MessageDialog(messageText(m), vm::dismissMessage) }
}

@Composable
private fun BalanceCard(w: Wallet) {
    SignifyCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Filled.Star, null, tint = SignifyTheme.colors.reward, modifier = Modifier.size(32.dp))
            Spacer(Modifier.width(SignifyTheme.spacing.sm))
            val balanceCd = stringResource(R.string.shop_balance_cd, w.balance)
            Column(Modifier.weight(1f).semantics(mergeDescendants = true) { contentDescription = balanceCd }) {
                Text("${w.balance} XP", style = MaterialTheme.typography.headlineSmall)
                Text(stringResource(R.string.shop_can_spend), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            FreezePill(w.freezes)
        }
        Spacer(Modifier.height(SignifyTheme.spacing.sm))
        Text(
            stringResource(R.string.shop_note, w.earnedXp),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun ItemRow(item: ShopItem, w: Wallet, onBuy: () -> Unit, onEquip: () -> Unit, onUnequip: () -> Unit) {
    val owned = item.slot != null && item.id in w.owned
    val equipped = item.slot != null && w.equipped[item.slot] == item.id
    val check = PurchaseRules.check(item, w)
    SignifyCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (item.category == ShopCategory.Mascot) {
                // Нарядов ещё нет: показываем самого барса, без выдуманной картинки наряда.
                com.signora.app.ui.designsystem.Mascot(com.signora.app.ui.designsystem.MascotPose.Hello, 56.dp, animated = false)
            } else ItemPreview(item.look)
            Spacer(Modifier.width(SignifyTheme.spacing.md))
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(item.title(), style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f, fill = false))
                    if (item.rare) {
                        Spacer(Modifier.width(6.dp))
                        StatusBadge(stringResource(R.string.shop_rare), SignifyTheme.colors.warning)
                    }
                }
                Text(item.description(), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                if (item.id == Shop.FREEZE_ID) {
                    Text(
                        if (w.freezes == 0) stringResource(R.string.shop_freeze_none) else stringResource(R.string.shop_freeze_stock, w.freezes, Shop.FREEZE_MAX),
                        style = MaterialTheme.typography.labelMedium,
                        color = if (w.freezes == 0) MaterialTheme.colorScheme.error else SignifyTheme.colors.freeze,
                    )
                }
            }
        }
        Spacer(Modifier.height(SignifyTheme.spacing.sm))
        when {
            item.comingSoon -> Row(verticalAlignment = Alignment.CenterVertically) {
                StatusBadge(stringResource(R.string.soon), MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(Modifier.width(SignifyTheme.spacing.sm))
                Text(stringResource(R.string.shop_drawing), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            equipped -> SecondaryButton(stringResource(R.string.shop_unequip), onUnequip)
            owned -> PrimaryButton(stringResource(R.string.shop_equip), onEquip)
            // Недоступная покупка — спокойная строка, а не большая серая кнопка.
            check == PurchaseCheck.FreezeLimit -> InfoLine(stringResource(R.string.shop_freeze_full, Shop.FREEZE_MAX, Shop.FREEZE_MAX))
            check is PurchaseCheck.NotEnoughXp -> InfoLine(stringResource(R.string.shop_not_enough, item.price, check.missing))
            else -> PrimaryButton(stringResource(R.string.shop_buy_for, item.price), onBuy)
        }
    }
}

@Composable
private fun InfoLine(text: String) {
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(vertical = 4.dp)) {
        Icon(Icons.Filled.Star, null, tint = SignifyTheme.colors.reward, modifier = Modifier.size(18.dp))
        Spacer(Modifier.width(6.dp))
        Text(text, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun ConfirmDialog(p: ShopViewModel.Pending, wallet: Wallet?, onConfirm: () -> Unit, onCancel: () -> Unit) {
    val balance = wallet?.balance ?: 0
    Dialog(onDismissRequest = onCancel) {
        Surface(shape = MaterialTheme.shapes.extraLarge, color = MaterialTheme.colorScheme.surfaceContainer) {
            Column(
                Modifier.fillMaxWidth().padding(SignifyTheme.spacing.lg),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(SignifyTheme.spacing.sm),
            ) {
                ItemPreview(p.item.look, 72.dp)
                Text(stringResource(R.string.shop_confirm_title, p.item.title()), style = MaterialTheme.typography.headlineSmall, textAlign = TextAlign.Center)
                Text(
                    stringResource(R.string.shop_confirm_text, p.item.price, (balance - p.item.price).coerceAtLeast(0)),
                    style = MaterialTheme.typography.bodyLarge,
                    textAlign = TextAlign.Center,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                PrimaryButton(if (p.busy) stringResource(R.string.shop_buying) else stringResource(R.string.shop_yes_buy), onConfirm, Modifier.padding(top = SignifyTheme.spacing.sm), enabled = !p.busy)
                QuietButton(stringResource(R.string.action_cancel), onCancel)
            }
        }
    }
}

@Composable
private fun MessageDialog(text: String, onDismiss: () -> Unit) {
    Dialog(onDismissRequest = onDismiss) {
        Surface(shape = MaterialTheme.shapes.extraLarge, color = MaterialTheme.colorScheme.surfaceContainer) {
            Column(Modifier.fillMaxWidth().padding(SignifyTheme.spacing.lg), horizontalAlignment = Alignment.CenterHorizontally) {
                Text(text, style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center)
                Spacer(Modifier.height(SignifyTheme.spacing.md))
                PrimaryButton(stringResource(R.string.action_ok), onDismiss)
            }
        }
    }
}
