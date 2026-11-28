package com.signora.app.ui.designsystem

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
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
import com.signora.app.ui.theme.SignoraTheme

/**
 * Ограничивает ширину контента на планшетах и в горизонтальной ориентации,
 * чтобы строки и кнопки не растягивались на весь экран.
 */
@Composable
fun ContentWidth(modifier: Modifier = Modifier, content: @Composable BoxScope.() -> Unit) {
    Box(modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        Box(Modifier.widthIn(max = SignoraTheme.spacing.contentMaxWidth).fillMaxSize(), content = content)
    }
}

/** Плашка «ДЕМО»: всё, что помечено MOCK DATA, не является эталоном жеста. */
@Composable
fun MockBadge(modifier: Modifier = Modifier) {
    Surface(
        color = SignoraTheme.colors.warning.copy(alpha = 0.15f),
        contentColor = SignoraTheme.colors.warning,
        shape = MaterialTheme.shapes.small,
        modifier = modifier.semantics { contentDescription = "Демонстрационные данные, не настоящий жест" },
    ) {
        Text("ДЕМО", style = MaterialTheme.typography.labelSmall, maxLines = 1, softWrap = false, modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp))
    }
}

/**
 * Видео жеста. Пока записей носителей нет ("placeholder"), рисуем серый блок.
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
    Box(
        modifier
            .fillMaxWidth()
            .then(if (height != null) Modifier.height(height) else Modifier.aspectRatio(4f / 3f))
            .clip(MaterialTheme.shapes.large)
            .background(MaterialTheme.colorScheme.surfaceVariant)
            .semantics { contentDescription = "Видео жеста: $label" },
        contentAlignment = Alignment.Center,
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Icon(Icons.Filled.PlayArrow, null, Modifier.size(56.dp), tint = MaterialTheme.colorScheme.outline)
            Text(
                if (video == "placeholder") "Видео жеста скоро появится" else video,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
            if (video == "placeholder" && noVideoHint != null) {
                Text(
                    noVideoHint,
                    color = SignoraTheme.colors.warning,
                    style = MaterialTheme.typography.titleMedium,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.padding(horizontal = SignoraTheme.spacing.md, vertical = SignoraTheme.spacing.xs),
                )
            }
        }
        if (mock) MockBadge(Modifier.align(Alignment.TopEnd).padding(SignoraTheme.spacing.sm))
    }
}

/** Колонка экрана со стандартными отступами. */
@Composable
fun ScreenColumn(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    Column(modifier.fillMaxSize().padding(SignoraTheme.spacing.md), content = content)
}
