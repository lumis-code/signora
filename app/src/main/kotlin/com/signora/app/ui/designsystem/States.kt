package com.signora.app.ui.designsystem

import com.signora.app.R
import androidx.compose.ui.res.stringResource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.Inbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.signora.app.ui.theme.SignifyTheme

/**
 * Три состояния любого экрана с данными. Экран выбирает одно через [UiState]
 * и не рисует свои варианты «загрузки» и «ошибки».
 */
sealed interface UiState<out T> {
    data object Loading : UiState<Nothing>
    data class Error(val message: String) : UiState<Nothing>
    data class Ready<T>(val data: T) : UiState<T>
}

@Composable
fun <T> StateContent(
    state: UiState<T>,
    onRetry: (() -> Unit)? = null,
    isEmpty: (T) -> Boolean = { false },
    emptyText: String? = null,
    content: @Composable (T) -> Unit,
) {
    when (state) {
        UiState.Loading -> LoadingView()
        is UiState.Error -> ErrorView(state.message, onRetry)
        is UiState.Ready -> if (isEmpty(state.data)) EmptyView(emptyText ?: stringResource(R.string.empty)) else content(state.data)
    }
}

@Composable
fun LoadingView(modifier: Modifier = Modifier) {
    val cd = stringResource(R.string.loading)
    Box(modifier.fillMaxSize().semantics { contentDescription = cd }, contentAlignment = Alignment.Center) {
        CircularProgressIndicator()
    }
}

@Composable
fun ErrorView(message: String, onRetry: (() -> Unit)?, modifier: Modifier = Modifier) {
    CenteredMessage(modifier) {
        Icon(Icons.Filled.ErrorOutline, null, Modifier.size(48.dp), tint = MaterialTheme.colorScheme.error)
        Spacer(Modifier.height(SignifyTheme.spacing.md))
        Text(stringResource(R.string.error_title), style = MaterialTheme.typography.titleLarge, textAlign = TextAlign.Center)
        Spacer(Modifier.height(SignifyTheme.spacing.sm))
        Text(errorText(message), color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
        if (onRetry != null) {
            Spacer(Modifier.height(SignifyTheme.spacing.lg))
            PrimaryButton(stringResource(R.string.action_retry), onRetry)
        }
    }
}

@Composable
fun EmptyView(text: String, modifier: Modifier = Modifier) {
    CenteredMessage(modifier) {
        Icon(Icons.Filled.Inbox, null, Modifier.size(48.dp), tint = MaterialTheme.colorScheme.outline)
        Spacer(Modifier.height(SignifyTheme.spacing.md))
        Text(text, style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center)
    }
}

@Composable
private fun CenteredMessage(modifier: Modifier, content: @Composable () -> Unit) {
    Column(
        modifier.fillMaxSize().padding(SignifyTheme.spacing.lg),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) { content() }
}

/** Коды ошибок для экрана ошибки. Текст — в string resources. */
object UiErrors {
    const val LOAD_FAILED = "load_failed"
    const val COURSE_NOT_FOUND = "course_not_found"
}

@Composable
private fun errorText(code: String): String = when (code) {
    UiErrors.COURSE_NOT_FOUND -> stringResource(R.string.error_course_not_found)
    else -> stringResource(R.string.error_load_failed)
}
