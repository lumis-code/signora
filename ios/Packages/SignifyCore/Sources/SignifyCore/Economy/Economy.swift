// Порт domain/economy/Economy.kt: магазин за XP и заморозка серии.
// XP один: баланс = заработано − потрачено. Второй «валюты» нет.

public enum ShopCategory: String, CaseIterable, Sendable { case streakProtection = "StreakProtection", mascot = "Mascot", themes = "Themes", collection = "Collection" }

/// Куда надевается предмет (один предмет на слот).
public enum Slot: String, CaseIterable, Hashable, Sendable { case profileTheme = "ProfileTheme", avatarFrame = "AvatarFrame", badge = "Badge" }

/// Как выглядит предмет. Только то, что действительно умеем рисовать.
public enum ItemLook: String, CaseIterable, Sendable {
    case freeze = "Freeze", themeCocoa = "ThemeCocoa", themeApricot = "ThemeApricot", themeNight = "ThemeNight",
         frameCoral = "FrameCoral", frameGold = "FrameGold", frameDouble = "FrameDouble",
         badgeFlame = "BadgeFlame", badgeStar = "BadgeStar", badgeHand = "BadgeHand"
}

public struct ShopItem: Equatable, Sendable {
    public var id: String
    public var category: ShopCategory
    public var price: Int
    /// nil = расходник (заморозка), не попадает в инвентарь.
    public var slot: Slot?
    public var look: ItemLook?
    /// true = готовится: «Скоро», купить нельзя.
    public var comingSoon: Bool = false
    public var rare: Bool = false
}

public enum Shop {
    public static let freezeId = "streak_freeze"
    public static let freezePrice = 200
    public static let freezeMax = 2

    /// Каталог — один в один с Android.
    public static let items: [ShopItem] = [
        ShopItem(id: freezeId, category: .streakProtection, price: freezePrice, slot: nil, look: .freeze),
        // Наряды для барса: нужны рисунки художника. Пока только «Скоро».
        ShopItem(id: "mascot_scarf_mint", category: .mascot, price: 150, slot: nil, look: nil, comingSoon: true),
        ShopItem(id: "mascot_hat", category: .mascot, price: 200, slot: nil, look: nil, comingSoon: true),
        ShopItem(id: "mascot_costume", category: .mascot, price: 450, slot: nil, look: nil, comingSoon: true, rare: true),
        ShopItem(id: "mascot_sparkles", category: .mascot, price: 350, slot: nil, look: nil, comingSoon: true, rare: true),
        ShopItem(id: "theme_cocoa", category: .themes, price: 400, slot: .profileTheme, look: .themeCocoa),
        ShopItem(id: "theme_apricot", category: .themes, price: 300, slot: .profileTheme, look: .themeApricot),
        ShopItem(id: "theme_night", category: .themes, price: 500, slot: .profileTheme, look: .themeNight, rare: true),
        ShopItem(id: "cards_style", category: .themes, price: 400, slot: nil, look: nil, comingSoon: true),
        ShopItem(id: "frame_coral", category: .collection, price: 100, slot: .avatarFrame, look: .frameCoral),
        ShopItem(id: "frame_gold", category: .collection, price: 200, slot: .avatarFrame, look: .frameGold),
        ShopItem(id: "frame_double", category: .collection, price: 300, slot: .avatarFrame, look: .frameDouble, rare: true),
        ShopItem(id: "badge_flame", category: .collection, price: 100, slot: .badge, look: .badgeFlame),
        ShopItem(id: "badge_star", category: .collection, price: 150, slot: .badge, look: .badgeStar),
        ShopItem(id: "badge_hand", category: .collection, price: 250, slot: .badge, look: .badgeHand, rare: true),
        ShopItem(id: "collection_awards", category: .collection, price: 0, slot: nil, look: nil, comingSoon: true),
    ]

    public static func item(_ id: String) -> ShopItem? { items.first { $0.id == id } }
}

/// Что сейчас есть у ученика.
public struct Wallet: Equatable, Sendable {
    public var earnedXp: Int = 0
    public var spentXp: Int = 0
    public var freezes: Int = 0
    public var owned: Set<String> = []
    public var equipped: [Slot: String] = [:]
    public var balance: Int { max(earnedXp - spentXp, 0) }
    public init(earnedXp: Int = 0, spentXp: Int = 0, freezes: Int = 0, owned: Set<String> = [], equipped: [Slot: String] = [:]) {
        self.earnedXp = earnedXp; self.spentXp = spentXp; self.freezes = freezes; self.owned = owned; self.equipped = equipped
    }
}

public enum PurchaseCheck: Equatable, Sendable {
    case ok, comingSoon, alreadyOwned, freezeLimit, notEnoughXp(missing: Int), unknownItem
}

public enum PurchaseRules {
    public static func check(_ item: ShopItem?, _ wallet: Wallet) -> PurchaseCheck {
        guard let item else { return .unknownItem }
        if item.comingSoon { return .comingSoon }
        if item.id == Shop.freezeId && wallet.freezes >= Shop.freezeMax { return .freezeLimit }
        if item.slot != nil && wallet.owned.contains(item.id) { return .alreadyOwned }
        if wallet.balance < item.price { return .notEnoughXp(missing: item.price - wallet.balance) }
        return .ok
    }
}

/// Заморозка серии.
/// - день — календарный день в часовом поясе телефона;
/// - заморозка закрывает пропущенный день, только если куплена не позже этого дня;
/// - если пропущено больше дней, чем есть заморозок, серия сгорает и заморозки НЕ тратятся;
/// - сегодняшний день никогда не замораживается.
public enum StreakFreezeRules {
    public static func daysToFreeze(activeDays: Set<LocalDate>, frozenDays: Set<LocalDate>, purchaseDays: [LocalDate], today: LocalDate) -> [LocalDate] {
        let covered = activeDays.union(frozenDays)
        guard let last = covered.filter({ $0 < today }).max() else { return [] }
        var gap = [LocalDate]()
        var d = last.plusDays(1)
        while d < today { gap.append(d); d = d.plusDays(1) }
        if gap.isEmpty { return [] }
        var used = frozenDays.count
        var plan = [LocalDate]()
        for day in gap {
            let bought = purchaseDays.filter { $0 <= day }.count
            if bought - used <= 0 { return [] }
            used += 1
            plan.append(day)
        }
        return plan
    }

    /// Заморозок в запасе.
    public static func stock(purchased: Int, used: Int) -> Int { max(purchased - used, 0) }
}
