package com.signora.app.ui.shop

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import com.signora.app.R
import com.signora.app.domain.economy.Shop
import com.signora.app.domain.economy.ShopCategory
import com.signora.app.domain.economy.ShopItem

/* Тексты магазина живут в ресурсах (переводятся), а в домене — только id и цены. */

private fun categoryRes(c: ShopCategory): Pair<Int, Int> = when (c) {
    ShopCategory.StreakProtection -> R.string.shop_cat_streak_protection to R.string.shop_cat_streak_protection_sub
    ShopCategory.Mascot -> R.string.shop_cat_mascot to R.string.shop_cat_mascot_sub
    ShopCategory.Themes -> R.string.shop_cat_themes to R.string.shop_cat_themes_sub
    ShopCategory.Collection -> R.string.shop_cat_collection to R.string.shop_cat_collection_sub
}

private fun itemRes(id: String): Pair<Int, Int> = when (id) {
    "streak_freeze" -> R.string.shop_streak_freeze to R.string.shop_streak_freeze_desc
    "mascot_scarf_mint" -> R.string.shop_mascot_scarf_mint to R.string.shop_mascot_scarf_mint_desc
    "mascot_hat" -> R.string.shop_mascot_hat to R.string.shop_mascot_hat_desc
    "mascot_costume" -> R.string.shop_mascot_costume to R.string.shop_mascot_costume_desc
    "mascot_sparkles" -> R.string.shop_mascot_sparkles to R.string.shop_mascot_sparkles_desc
    "theme_cocoa" -> R.string.shop_theme_cocoa to R.string.shop_theme_cocoa_desc
    "theme_apricot" -> R.string.shop_theme_apricot to R.string.shop_theme_apricot_desc
    "theme_night" -> R.string.shop_theme_night to R.string.shop_theme_night_desc
    "cards_style" -> R.string.shop_cards_style to R.string.shop_cards_style_desc
    "frame_coral" -> R.string.shop_frame_coral to R.string.shop_frame_coral_desc
    "frame_gold" -> R.string.shop_frame_gold to R.string.shop_frame_gold_desc
    "frame_double" -> R.string.shop_frame_double to R.string.shop_frame_double_desc
    "badge_flame" -> R.string.shop_badge_flame to R.string.shop_badge_flame_desc
    "badge_star" -> R.string.shop_badge_star to R.string.shop_badge_star_desc
    "badge_hand" -> R.string.shop_badge_hand to R.string.shop_badge_hand_desc
    "collection_awards" -> R.string.shop_collection_awards to R.string.shop_collection_awards_desc
    else -> R.string.shop_unknown to R.string.shop_unknown
}

@Composable fun ShopCategory.title(): String = stringResource(categoryRes(this).first)
@Composable fun ShopCategory.subtitle(): String = stringResource(categoryRes(this).second)
@Composable fun ShopItem.title(): String = stringResource(itemRes(id).first)
@Composable fun ShopItem.description(): String = stringResource(itemRes(id).second, Shop.FREEZE_MAX)
