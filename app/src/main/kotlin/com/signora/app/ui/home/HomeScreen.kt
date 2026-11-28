package com.signora.app.ui.home

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.PlayCircle
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.signora.app.AppContainer
import com.signora.app.ui.simpleFactory
import com.signora.app.ui.theme.SuccessColor

@Composable
fun HomeScreen(container: AppContainer, userName: String?, onOpenLesson: (String) -> Unit) {
    val vm: HomeViewModel = viewModel(factory = simpleFactory { HomeViewModel(container.lessons, container.progress) })
    val state by vm.state.collectAsStateWithLifecycle()

    LazyColumn(
        Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Привет, ${userName ?: "друг"}!", style = MaterialTheme.typography.headlineSmall)
                    Text(state.courseTitle, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                AssistChip(onClick = {}, label = { Text("${state.xp} XP") })
            }
        }
        items(state.modules, key = { it.id }) { module ->
            ModuleCard(module, onOpenLesson)
        }
    }
}

@Composable
private fun ModuleCard(module: ModuleItem, onOpenLesson: (String) -> Unit) {
    Card(
        Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
    ) {
        Column(Modifier.padding(16.dp)) {
            Text(module.title, style = MaterialTheme.typography.titleLarge)
            Text(module.description, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.height(8.dp))
            LinearProgressIndicator(
                progress = { if (module.lessons.isEmpty()) 0f else module.doneCount.toFloat() / module.lessons.size },
                modifier = Modifier.fillMaxWidth(),
            )
            Spacer(Modifier.height(8.dp))
            module.lessons.forEachIndexed { i, lesson ->
                if (i > 0) HorizontalDivider()
                LessonRow(lesson, onOpenLesson)
            }
        }
    }
}

@Composable
private fun LessonRow(lesson: LessonItem, onOpenLesson: (String) -> Unit) {
    val enabled = lesson.status != LessonStatus.ComingSoon
    Row(
        Modifier
            .fillMaxWidth()
            .clickable(enabled = enabled) { onOpenLesson(lesson.id) }
            .padding(vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        val (icon, tint) = when (lesson.status) {
            LessonStatus.Done -> Icons.Filled.CheckCircle to SuccessColor
            LessonStatus.Available -> Icons.Filled.PlayCircle to MaterialTheme.colorScheme.primary
            LessonStatus.ComingSoon -> Icons.Filled.Lock to MaterialTheme.colorScheme.outline
        }
        Icon(icon, contentDescription = null, tint = tint)
        Spacer(Modifier.width(12.dp))
        Text(
            lesson.title,
            modifier = Modifier.weight(1f),
            color = if (enabled) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.outline,
        )
        if (lesson.status == LessonStatus.ComingSoon) {
            Text("скоро", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.outline)
        }
    }
}
