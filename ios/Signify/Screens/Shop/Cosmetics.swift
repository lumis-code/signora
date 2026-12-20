import SignifyCore
import SwiftUI

// Порт ui/shop/Cosmetics.kt и ShopTexts.kt: как выглядят предметы магазина.
// Всё нарисовано кодом из цветов бренда, поэтому это настоящие предметы, а не заглушки.

/// Цвета карточки профиля для темы из магазина.
struct ProfileThemeColors {
    let background: Color, content: Color, muted: Color, accent: Color

    static func of(_ look: ItemLook?) -> ProfileThemeColors {
        switch look {
        case .themeCocoa?:
            ProfileThemeColors(background: Color(hex: Palette.cocoa), content: .white, muted: .white.opacity(0.85), accent: Color(hex: Palette.apricot))
        case .themeApricot?:
            ProfileThemeColors(background: Color(hex: Palette.apricot), content: Color(hex: Palette.darkBrown),
                               muted: Color(hex: Palette.darkBrown).opacity(0.8), accent: Color(hex: Palette.cocoa))
        case .themeNight?:
            ProfileThemeColors(background: Color(hex: Palette.nightCard), content: Color(hex: Palette.nightText),
                               muted: Color(hex: Palette.nightMuted), accent: Color(hex: Palette.coralGlow))
        default:
            ProfileThemeColors(background: SignifyColor.surfaceContainer, content: SignifyColor.onSurface,
                               muted: SignifyColor.onSurfaceVariant, accent: SignifyColor.primary)
        }
    }
}

enum ShopTexts {
    static func categoryTitle(_ c: ShopCategory, _ s: L10n) -> String { s("shop_cat_\(catKey(c))") }
    static func categorySubtitle(_ c: ShopCategory, _ s: L10n) -> String { s("shop_cat_\(catKey(c))_sub") }
    static func title(_ item: ShopItem, _ s: L10n) -> String { s("shop_\(itemKey(item.id))") }
    static func description(_ item: ShopItem, _ s: L10n) -> String { s("shop_\(itemKey(item.id))_desc", Shop.freezeMax) }

    private static func catKey(_ c: ShopCategory) -> String {
        switch c {
        case .streakProtection: "streak_protection"
        case .mascot: "mascot"
        case .themes: "themes"
        case .collection: "collection"
        }
    }

    private static func itemKey(_ id: String) -> String { Shop.item(id) == nil ? "unknown" : id }

    static func badgeIcon(_ look: ItemLook?) -> String? {
        switch look {
        case .badgeFlame?: "flame.fill"
        case .badgeStar?: "star.fill"
        case .badgeHand?: "hand.raised.fill"
        default: nil
        }
    }
}

/// Аватар: первая буква имени в круге, с рамкой из магазина.
struct Avatar: View {
    let name: String
    let frame: ItemLook?
    var size: CGFloat = 64

    var body: some View {
        let letter = name.trimmingCharacters(in: .whitespaces).first.map { String($0).uppercased() } ?? "?"
        ZStack {
            Circle().fill(SignifyColor.primaryContainer)
                .overlay(Text(letter).font(SignifyFont.make(size * 0.38, 800)).foregroundStyle(SignifyColor.onPrimaryContainer))
                .padding(frame == nil ? 0 : (frame == .frameDouble ? 11 : 6))
            switch frame {
            case .frameCoral?: Circle().strokeBorder(SignifyColor.primary, lineWidth: 4)
            case .frameGold?: Circle().strokeBorder(SignifyColor.reward, lineWidth: 4)
            case .frameDouble?:
                Circle().strokeBorder(SignifyColor.reward, lineWidth: 3)
                Circle().strokeBorder(SignifyColor.primary, lineWidth: 3).padding(5)
            default: EmptyView()
            }
        }
        .frame(width: size, height: size)
        .accessibilityHidden(true)
    }
}

/// Значок рядом с именем.
struct ItemBadge: View {
    let look: ItemLook?
    var size: CGFloat = 28
    var body: some View {
        if let icon = ShopTexts.badgeIcon(look) {
            Image(systemName: icon).font(.system(size: size * 0.5, weight: .bold)).foregroundStyle(SignifyColor.reward)
                .frame(width: size, height: size)
                .background(Circle().fill(SignifyColor.reward.opacity(0.2)))
                .accessibilityHidden(true)
        }
    }
}

private struct Pill: View {
    let systemImage: String
    let text: String
    let description: String
    let colors: ProfileThemeColors
    var body: some View {
        HStack(spacing: 4) {
            Image(systemName: systemImage).font(.system(size: 14, weight: .bold))
            Text(text).font(SignifyFont.labelMedium()).lineLimit(1).minimumScaleFactor(0.7)
        }
        .foregroundStyle(colors.content)
        .padding(.horizontal, 10).padding(.vertical, 6)
        .background(Capsule().fill(colors.content.opacity(0.1)))
        .accessibilityElement(children: .ignore)
        .accessibilityLabel(description)
    }
}

/// Заморозки серии: «1/2».
struct FreezePill: View {
    let freezes: Int
    var colors: ProfileThemeColors = .of(nil)
    @EnvironmentObject private var env: AppEnvironment
    var body: some View {
        Pill(systemImage: "snowflake", text: "\(freezes)/\(Shop.freezeMax)",
             description: freezes == 0 ? env.strings("freeze_none") : env.strings("freeze_stock_cd", freezes, Shop.freezeMax),
             colors: colors)
    }
}

/// Карточка профиля: аватар с рамкой, имя, значок, серия и заморозки. Тема карточки — из магазина.
struct ProfileCard: View {
    let name: String
    let streakDays: Int
    let wallet: Wallet
    /// Ссылка «Магазин» на карточке (как на Android в «Прогрессе»).
    var shopLink = false
    @EnvironmentObject private var env: AppEnvironment

    private func look(_ slot: Slot) -> ItemLook? { wallet.equipped[slot].flatMap { Shop.item($0)?.look } }

    var body: some View {
        let t = ProfileThemeColors.of(look(.profileTheme))
        let shape = RoundedRectangle(cornerRadius: Radius.lg, style: .continuous)
        VStack(alignment: .leading, spacing: Spacing.sm) {
            HStack(spacing: Spacing.md) {
                Avatar(name: name, frame: look(.avatarFrame))
                VStack(alignment: .leading, spacing: 2) {
                    HStack(spacing: Spacing.sm) {
                        Text(name).font(SignifyFont.titleLarge()).lineLimit(1).minimumScaleFactor(0.7)
                        ItemBadge(look: look(.badge))
                    }
                    Text(env.strings("xp_earned", wallet.earnedXp)).font(SignifyFont.bodyMedium()).foregroundStyle(t.muted).paragraph()
                }
                Spacer(minLength: 0)
            }
            // Серия, заморозки и «Магазин» в ряд; с крупным шрифтом «Магазин» уходит на свою строку.
            ViewThatFits(in: .horizontal) {
                HStack(spacing: Spacing.sm) {
                    pills(t)
                    Spacer(minLength: 0)
                    shopButton(t)
                }
                VStack(alignment: .leading, spacing: Spacing.xs) {
                    HStack(spacing: Spacing.sm) { pills(t) }
                    shopButton(t)
                }
            }
        }
        .foregroundStyle(t.content)
        .padding(Spacing.md)
        .frame(maxWidth: .infinity, alignment: .leading)
        .background(shape.fill(t.background))
        .cardEdge(shape)
    }

    @ViewBuilder private func pills(_ t: ProfileThemeColors) -> some View {
        Pill(systemImage: "flame.fill", text: env.strings.plural("days", count: streakDays, streakDays),
             description: env.strings.plural("streak_days_cd", count: streakDays, streakDays), colors: t)
        FreezePill(freezes: wallet.freezes, colors: t)
    }

    @ViewBuilder private func shopButton(_ t: ProfileThemeColors) -> some View {
        if shopLink {
            NavigationLink(value: Route.shop) {
                Text(env.strings("shop")).font(SignifyFont.labelLarge()).foregroundStyle(t.content)
                    .frame(minHeight: Spacing.touchTarget).padding(.horizontal, Spacing.sm)
            }
            .buttonStyle(.plain)
        }
    }
}

/// Маленькое превью предмета в магазине.
struct ItemPreview: View {
    let look: ItemLook?
    var size: CGFloat = 56

    var body: some View {
        ZStack {
            switch look {
            case .freeze?:
                Circle().fill(SignifyColor.freezeContainer)
                Image(systemName: "snowflake").font(.system(size: size * 0.45, weight: .bold)).foregroundStyle(SignifyColor.freeze)
            case .themeCocoa?, .themeApricot?, .themeNight?:
                RoundedRectangle(cornerRadius: Radius.sm, style: .continuous).fill(ProfileThemeColors.of(look).background)
                Circle().fill(ProfileThemeColors.of(look).accent).frame(width: size * 0.3, height: size * 0.3)
            case .frameCoral?, .frameGold?, .frameDouble?:
                Avatar(name: "A", frame: look, size: size)
            case .badgeFlame?, .badgeStar?, .badgeHand?:
                ItemBadge(look: look, size: size * 0.8)
            case nil:
                Circle().fill(SignifyColor.surfaceContainerHighest)
            }
        }
        .frame(width: size, height: size)
        .accessibilityHidden(true)
    }
}
