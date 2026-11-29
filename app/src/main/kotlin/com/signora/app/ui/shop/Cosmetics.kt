package com.signora.app.ui.shop

import com.signora.app.R
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AcUnit
import androidx.compose.material.icons.filled.LocalFireDepartment
import androidx.compose.material.icons.filled.PanTool
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.signora.app.domain.economy.ItemLook
import com.signora.app.domain.economy.Shop
import com.signora.app.domain.economy.Slot
import com.signora.app.domain.economy.Wallet
import com.signora.app.ui.designsystem.softShadow
import com.signora.app.ui.theme.SignifyPalette
import com.signora.app.ui.theme.SignifyTheme

/*
 * Как выглядят предметы магазина. Всё нарисовано кодом из цветов бренда:
 * картинок для них не нужно, поэтому это настоящие предметы, а не заглушки.
 */

/** Цвета карточки профиля для темы. */
data class ProfileThemeColors(val background: Color, val content: Color, val muted: Color, val accent: Color)

@Composable
fun profileTheme(look: ItemLook?): ProfileThemeColors {
    val scheme = MaterialTheme.colorScheme
    return when (look) {
        ItemLook.ThemeCocoa -> ProfileThemeColors(SignifyPalette.Cocoa, Color.White, Color.White.copy(alpha = 0.85f), SignifyPalette.Apricot)
        ItemLook.ThemeApricot -> ProfileThemeColors(SignifyPalette.Apricot, SignifyPalette.DarkBrown, SignifyPalette.DarkBrown.copy(alpha = 0.8f), SignifyPalette.Cocoa)
        ItemLook.ThemeNight -> ProfileThemeColors(SignifyPalette.NightCard, SignifyPalette.NightText, SignifyPalette.NightMuted, SignifyPalette.CoralGlow)
        else -> ProfileThemeColors(scheme.surfaceContainer, scheme.onSurface, scheme.onSurfaceVariant, scheme.primary)
    }
}

fun badgeIcon(look: ItemLook?): ImageVector? = when (look) {
    ItemLook.BadgeFlame -> Icons.Filled.LocalFireDepartment
    ItemLook.BadgeStar -> Icons.Filled.Star
    ItemLook.BadgeHand -> Icons.Filled.PanTool
    else -> null
}

/** Аватар: первая буква имени в круге, с рамкой из магазина. */
@Composable
fun Avatar(name: String, frame: ItemLook?, size: Dp = 64.dp) {
    val scheme = MaterialTheme.colorScheme
    val reward = SignifyTheme.colors.reward
    val ring: Modifier = when (frame) {
        ItemLook.FrameCoral -> Modifier.border(4.dp, scheme.primary, CircleShape)
        ItemLook.FrameGold -> Modifier.border(4.dp, reward, CircleShape)
        ItemLook.FrameDouble -> Modifier.border(3.dp, reward, CircleShape).padding(5.dp).border(3.dp, scheme.primary, CircleShape)
        else -> Modifier
    }
    Box(Modifier.size(size).then(ring).padding(if (frame == null) 0.dp else 6.dp), contentAlignment = Alignment.Center) {
        Box(Modifier.fillMaxSize().background(scheme.primaryContainer, CircleShape), contentAlignment = Alignment.Center) {
            Text(
                name.trim().firstOrNull()?.uppercase() ?: "?",
                style = MaterialTheme.typography.headlineSmall,
                color = scheme.onPrimaryContainer,
            )
        }
    }
}

/** Значок рядом с именем. */
@Composable
fun Badge(look: ItemLook?, size: Dp = 28.dp) {
    val icon = badgeIcon(look) ?: return
    Box(
        Modifier.size(size).background(SignifyTheme.colors.reward.copy(alpha = 0.2f), CircleShape),
        contentAlignment = Alignment.Center,
    ) { Icon(icon, null, tint = SignifyTheme.colors.reward, modifier = Modifier.size(size * 0.62f)) }
}

/**
 * Карточка профиля: аватар с рамкой, имя, значок, серия и заморозки.
 * Тема карточки — из магазина.
 */
@Composable
fun ProfileCard(name: String, streakDays: Int, wallet: Wallet, onOpenShop: (() -> Unit)?, modifier: Modifier = Modifier) {
    val themeLook = wallet.equipped[Slot.ProfileTheme]?.let { Shop.item(it)?.look }
    val frameLook = wallet.equipped[Slot.AvatarFrame]?.let { Shop.item(it)?.look }
    val badgeLook = wallet.equipped[Slot.Badge]?.let { Shop.item(it)?.look }
    val t = profileTheme(themeLook)
    val shape = MaterialTheme.shapes.large
    Surface(
        shape = shape,
        color = t.background,
        contentColor = t.content,
        modifier = modifier.fillMaxWidth().softShadow(shape, 4.dp),
    ) {
        Column(Modifier.padding(SignifyTheme.spacing.md)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Avatar(name, frameLook)
                Spacer(Modifier.width(SignifyTheme.spacing.md))
                Column(Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            name,
                            style = MaterialTheme.typography.titleLarge,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false),
                        )
                        if (badgeLook != null) {
                            Spacer(Modifier.width(SignifyTheme.spacing.sm))
                            Badge(badgeLook)
                        }
                    }
                    Text(stringResource(R.string.xp_earned, wallet.earnedXp), style = MaterialTheme.typography.bodyMedium, color = t.muted)
                }
            }
            Spacer(Modifier.padding(top = SignifyTheme.spacing.sm))
            Row(horizontalArrangement = Arrangement.spacedBy(SignifyTheme.spacing.sm), verticalAlignment = Alignment.CenterVertically) {
                Pill(Icons.Filled.LocalFireDepartment, pluralStringResource(R.plurals.days, streakDays, streakDays), pluralStringResource(R.plurals.streak_days_cd, streakDays, streakDays), t)
                FreezePill(wallet.freezes, t)
                Spacer(Modifier.weight(1f))
                if (onOpenShop != null) {
                    androidx.compose.material3.TextButton(onClick = onOpenShop) {
                        Text(stringResource(R.string.shop), style = MaterialTheme.typography.labelLarge, color = t.content)
                    }
                }
            }
        }
    }
}

@Composable
private fun Pill(icon: ImageVector, text: String, description: String, t: ProfileThemeColors) {
    Surface(color = t.content.copy(alpha = 0.1f), contentColor = t.content, shape = CircleShape) {
        Row(
            Modifier.padding(horizontal = 10.dp, vertical = 6.dp).semantics(mergeDescendants = true) { contentDescription = description },
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(icon, null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(4.dp))
            Text(text, style = MaterialTheme.typography.labelMedium)
        }
    }
}

@Composable
fun FreezePill(freezes: Int, t: ProfileThemeColors = profileTheme(null)) {
    Pill(
        Icons.Filled.AcUnit,
        "$freezes/${Shop.FREEZE_MAX}",
        if (freezes == 0) stringResource(R.string.freeze_none) else stringResource(R.string.freeze_stock_cd, freezes, Shop.FREEZE_MAX),
        t,
    )
}

/** Маленькое превью предмета в магазине. */
@Composable
fun ItemPreview(look: ItemLook?, size: Dp = 56.dp) {
    val scheme = MaterialTheme.colorScheme
    Box(Modifier.size(size), contentAlignment = Alignment.Center) {
        when (look) {
            ItemLook.Freeze -> Box(Modifier.size(size).background(SignifyTheme.colors.freezeContainer, CircleShape), contentAlignment = Alignment.Center) {
                Icon(Icons.Filled.AcUnit, null, tint = SignifyTheme.colors.freeze, modifier = Modifier.size(size * 0.55f))
            }
            ItemLook.ThemeCocoa, ItemLook.ThemeApricot, ItemLook.ThemeNight -> {
                val t = profileTheme(look)
                Box(Modifier.size(size).background(t.background, MaterialTheme.shapes.small), contentAlignment = Alignment.Center) {
                    Box(Modifier.size(size * 0.3f).background(t.accent, CircleShape))
                }
            }
            ItemLook.FrameCoral, ItemLook.FrameGold, ItemLook.FrameDouble -> Avatar("A", look, size)
            ItemLook.BadgeFlame, ItemLook.BadgeStar, ItemLook.BadgeHand -> Badge(look, size * 0.8f)
            null -> Box(Modifier.size(size).background(scheme.surfaceContainerHighest, CircleShape))
        }
    }
}


