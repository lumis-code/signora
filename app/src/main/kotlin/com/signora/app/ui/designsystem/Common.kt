package com.signora.app.ui.designsystem

import com.signora.app.R
import androidx.compose.ui.res.stringResource
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.signora.app.ui.theme.SignifyTheme

/**
 * Ограничивает ширину контента на планшетах и в горизонтальной ориентации,
 * чтобы строки и кнопки не растягивались на весь экран.
 */
@Composable
fun ContentWidth(modifier: Modifier = Modifier, content: @Composable BoxScope.() -> Unit) {
    Box(modifier.fillMaxSize().background(MaterialTheme.colorScheme.background), contentAlignment = Alignment.TopCenter) {
        Box(Modifier.widthIn(max = SignifyTheme.spacing.contentMaxWidth).fillMaxSize(), content = content)
    }
}

/** Плашка «ДЕМО»: всё, что помечено MOCK DATA, не является эталоном жеста. */
@Composable
fun MockBadge(modifier: Modifier = Modifier) {
    val cd = stringResource(R.string.demo_cd)
    StatusBadge(
        stringResource(R.string.demo),
        SignifyTheme.colors.warning,
        modifier.semantics { contentDescription = cd },
    )
}

/**
 * Видео жеста. Пока записей носителей нет ("placeholder"), рисуем мягкую плашку.
 * Позже здесь будет плеер Media3, остальные экраны не изменятся.
 */
@Composable
fun SignVideo(
    video: String,
    label: String,
    modifier: Modifier = Modifier,
    mock: Boolean = false,
    /** Фиксированная высота (для маленьких превью); иначе пропорции 4:3. */
    height: Dp? = null,
    /**
     * Подсказка, пока видео нет («placeholder»). Без видео ответ можно только угадать,
     * поэтому честно показываем, какой здесь будет жест.
     */
    noVideoHint: String? = null,
) {
    val videoCd = stringResource(R.string.video_cd, label)
    Box(
        modifier
            .fillMaxWidth()
            .then(if (height != null) Modifier.height(height) else Modifier.aspectRatio(4f / 3f))
            .clip(MaterialTheme.shapes.large)
            .background(SignifyTheme.colors.illustrationBackdrop)
            .semantics { contentDescription = videoCd },
        contentAlignment = Alignment.Center,
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Box(
                Modifier.size(56.dp).background(MaterialTheme.colorScheme.surfaceContainer, CircleShape),
                contentAlignment = Alignment.Center,
            ) { Icon(Icons.Filled.PlayArrow, null, Modifier.size(32.dp), tint = MaterialTheme.colorScheme.primary) }
            // Имя файла видео ученику не показываем: это служебная строка.
            if (video == "placeholder") {
                Spacer(Modifier.height(SignifyTheme.spacing.sm))
                Text(
                    stringResource(R.string.video_soon),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    style = MaterialTheme.typography.bodyMedium,
                    textAlign = TextAlign.Center,
                )
            }
            if (video == "placeholder" && noVideoHint != null) {
                Text(
                    noVideoHint,
                    color = MaterialTheme.colorScheme.onSurface,
                    style = MaterialTheme.typography.titleMedium,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.padding(horizontal = SignifyTheme.spacing.md, vertical = SignifyTheme.spacing.xs),
                )
            }
        }
        if (mock) MockBadge(Modifier.align(Alignment.TopEnd).padding(SignifyTheme.spacing.sm + 4.dp))
    }
}

/** Колонка экрана со стандартными отступами. */
@Composable
fun ScreenColumn(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    Column(modifier.fillMaxSize().padding(SignifyTheme.spacing.md), content = content)
}
