import SignifyCore
import SignifyData
import SwiftUI

// Порт ui/shop/ShopScreen.kt: тратим заработанные XP. Уроки и главы за XP не продаются.

struct ShopScreen: View {
    @EnvironmentObject private var env: AppEnvironment

    /// Открытое подтверждение покупки. purchaseId создаётся один раз (повторное нажатие не купит дважды).
    private struct Pending { let item: ShopItem; let purchaseId: String; var busy = false }
    private enum Message { case bought(ShopItem), refused(PurchaseCheck) }

    @State private var pending: Pending?
    @State private var message: Message?

    /// Товары по разделам: каталог постоянный, делим его один раз, а не при каждой перерисовке.
    private struct ShopSection { let category: ShopCategory; let items: [ShopItem] }
    private static let sections: [ShopSection] =
        ShopCategory.allCases.map { c in ShopSection(category: c, items: Shop.items.filter { $0.category == c }) }

    var body: some View {
        let w = env.wallet()
        ScrollView {
            LazyVStack(alignment: .leading, spacing: Spacing.sm) {
                BalanceCard(wallet: w)
                ForEach(Self.sections, id: \.category) { section in
                    let category = section.category
                    VStack(alignment: .leading, spacing: 2) {
                        Text(ShopTexts.categoryTitle(category, env.strings)).font(SignifyFont.titleLarge())
                            .accessibilityAddTraits(.isHeader)
                        Text(ShopTexts.categorySubtitle(category, env.strings)).font(SignifyFont.bodyMedium())
                            .foregroundStyle(SignifyColor.onSurfaceVariant)
                    }
                    .padding(.top, Spacing.md).padding(.bottom, 2)
                    ForEach(section.items, id: \.id) { item in
                        ItemRow(item: item, wallet: w,
                                onBuy: { ask(item) },
                                onEquip: { env.economy.equip(item); env.changed() },
                                onUnequip: { if let slot = item.slot { env.economy.unequip(slot); env.changed() } })
                    }
                }
            }
            .padding(.horizontal, Spacing.md).padding(.bottom, Spacing.xl)
            .contentWidth()
        }
        .background(SignifyColor.background.ignoresSafeArea())
        .navigationTitle(env.strings("shop"))
        .signifyDialog(isPresented: pending != nil, onDismiss: cancel) {
            if let p = pending { confirmContent(p, balance: w.balance) }
        }
        .signifyDialog(isPresented: message != nil, onDismiss: { message = nil }) {
            if let message {
                Text(messageText(message)).font(SignifyFont.titleMedium()).multilineTextAlignment(.center).paragraph()
                PrimaryButton(env.strings("action_ok")) { self.message = nil }.padding(.top, Spacing.sm)
            }
        }
    }

    private func ask(_ item: ShopItem) {
        guard pending == nil else { return }
        pending = Pending(item: item, purchaseId: UUID().uuidString)
    }

    private func cancel() {
        if pending?.busy == true { return }
        pending = nil
    }

    private func confirm() {
        guard var p = pending, !p.busy else { return } // двойное нажатие «Купить»
        p.busy = true
        pending = p
        switch env.economy.purchase(itemId: p.item.id, purchaseId: p.purchaseId) {
        case .done(let item): message = .bought(item)
        case .refused(let reason): message = .refused(reason)
        }
        pending = nil
        env.changed()
    }

    @ViewBuilder private func confirmContent(_ p: Pending, balance: Int) -> some View {
        ItemPreview(look: p.item.look, size: 72)
        Text(env.strings("shop_confirm_title", ShopTexts.title(p.item, env.strings)))
            .font(SignifyFont.headlineSmall()).multilineTextAlignment(.center).paragraph()
        Text(env.strings("shop_confirm_text", p.item.price, max(balance - p.item.price, 0)))
            .font(SignifyFont.bodyLarge()).foregroundStyle(SignifyColor.onSurfaceVariant).multilineTextAlignment(.center).paragraph()
        PrimaryButton(p.busy ? env.strings("shop_buying") : env.strings("shop_yes_buy"), action: confirm)
            .disabled(p.busy).padding(.top, Spacing.sm)
        QuietButton(env.strings("action_cancel"), action: cancel)
    }

    private func messageText(_ m: Message) -> String {
        switch m {
        case .bought(let item):
            let title = ShopTexts.title(item, env.strings)
            return item.slot != nil ? env.strings("shop_bought_cosmetic", title) : env.strings("shop_bought_freeze", title)
        case .refused(let reason):
            switch reason {
            case .notEnoughXp(let missing): return env.strings("shop_refused_xp", missing)
            case .freezeLimit: return env.strings("shop_refused_limit", Shop.freezeMax)
            case .alreadyOwned: return env.strings("shop_refused_owned")
            case .comingSoon: return env.strings("shop_refused_soon")
            case .unknownItem: return env.strings("shop_refused_unknown")
            case .ok: return ""
            }
        }
    }
}

private struct BalanceCard: View {
    let wallet: Wallet
    @EnvironmentObject private var env: AppEnvironment
    var body: some View {
        SignifyCard {
            // Звезда, баланс и заморозки в ряд; не помещается (крупный шрифт) — заморозки уходят под баланс.
            ViewThatFits(in: .horizontal) {
                HStack(spacing: Spacing.sm) {
                    star
                    balance
                    Spacer(minLength: 0)
                    FreezePill(freezes: wallet.freezes)
                }
                VStack(alignment: .leading, spacing: Spacing.sm) {
                    HStack(alignment: .firstTextBaseline, spacing: Spacing.sm) {
                        star
                        balance
                    }
                    FreezePill(freezes: wallet.freezes)
                }
            }
            Text(env.strings("shop_note", wallet.earnedXp)).font(SignifyFont.bodySmall())
                .foregroundStyle(SignifyColor.onSurfaceVariant).paragraph().padding(.top, Spacing.sm)
        }
    }

    private var star: some View {
        Image(systemName: "star.fill").font(.system(size: 28)).foregroundStyle(SignifyColor.reward).accessibilityHidden(true)
    }

    private var balance: some View {
        VStack(alignment: .leading, spacing: 2) {
            Text(env.strings("xp_amount", wallet.balance)).font(SignifyFont.headlineSmall()).lineLimit(1).minimumScaleFactor(0.6)
            Text(env.strings("shop_can_spend")).font(SignifyFont.bodyMedium()).foregroundStyle(SignifyColor.onSurfaceVariant).paragraph()
        }
        .accessibilityElement(children: .ignore)
        .accessibilityLabel(env.strings("shop_balance_cd", wallet.balance))
    }
}

private struct ItemRow: View {
    let item: ShopItem
    let wallet: Wallet
    let onBuy: () -> Void
    let onEquip: () -> Void
    let onUnequip: () -> Void
    @EnvironmentObject private var env: AppEnvironment

    var body: some View {
        let owned = item.slot != nil && wallet.owned.contains(item.id)
        let equipped = item.slot != nil && item.slot.flatMap { wallet.equipped[$0] } == item.id
        let check = PurchaseRules.check(item, wallet)
        SignifyCard {
            HStack(spacing: Spacing.md) {
                if item.category == .mascot {
                    // Нарядов ещё нет: показываем самого барса, без выдуманной картинки наряда.
                    Mascot(.hello, size: 56, animated: false).frame(width: 56, height: 56)
                } else {
                    ItemPreview(look: item.look)
                }
                VStack(alignment: .leading, spacing: 2) {
                    // Название и «Редкий» в ряд, а если тесно — плашка под названием.
                    AdaptiveStack(spacing: 6) {
                        Text(ShopTexts.title(item, env.strings)).font(SignifyFont.titleMedium()).paragraph()
                        if item.rare { StatusBadge(text: env.strings("shop_rare"), color: SignifyColor.warning) }
                    }
                    Text(ShopTexts.description(item, env.strings)).font(SignifyFont.bodyMedium())
                        .foregroundStyle(SignifyColor.onSurfaceVariant).fixedSize(horizontal: false, vertical: true)
                    if item.id == Shop.freezeId {
                        Text(wallet.freezes == 0 ? env.strings("shop_freeze_none") : env.strings("shop_freeze_stock", wallet.freezes, Shop.freezeMax))
                            .font(SignifyFont.labelMedium()).paragraph()
                            .foregroundStyle(wallet.freezes == 0 ? SignifyColor.error : SignifyColor.freeze)
                    }
                }
                Spacer(minLength: 0)
            }
            Group {
                if item.comingSoon {
                    AdaptiveStack(spacing: Spacing.sm) {
                        StatusBadge(text: env.strings("soon"), color: SignifyColor.onSurfaceVariant)
                        Text(env.strings("shop_drawing")).font(SignifyFont.bodySmall()).foregroundStyle(SignifyColor.onSurfaceVariant).paragraph()
                    }
                } else if equipped {
                    SecondaryButton(env.strings("shop_unequip"), action: onUnequip)
                } else if owned {
                    PrimaryButton(env.strings("shop_equip"), action: onEquip)
                } else if check == .freezeLimit {
                    // Недоступная покупка — спокойная строка, а не большая серая кнопка.
                    InfoLine(text: env.strings("shop_freeze_full", Shop.freezeMax, Shop.freezeMax))
                } else if case .notEnoughXp(let missing) = check {
                    InfoLine(text: env.strings("shop_not_enough", item.price, missing))
                } else {
                    PrimaryButton(env.strings("shop_buy_for", item.price), action: onBuy)
                }
            }
            .padding(.top, Spacing.sm)
        }
    }
}

private struct InfoLine: View {
    let text: String
    var body: some View {
        // Звезда на уровне первой строки, даже если текст перенёсся.
        HStack(alignment: .firstTextBaseline, spacing: 6) {
            Image(systemName: "star.fill").font(.system(size: 15)).foregroundStyle(SignifyColor.reward).accessibilityHidden(true)
            Text(text).font(SignifyFont.labelLarge()).foregroundStyle(SignifyColor.onSurfaceVariant).paragraph()
        }
        .padding(.vertical, 4)
    }
}
