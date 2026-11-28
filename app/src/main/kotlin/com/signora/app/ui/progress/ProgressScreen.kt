package com.signora.app.ui.progress

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Card
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.signora.app.AppContainer
import com.signora.app.data.auth.User
import com.signora.app.ui.home.HomeViewModel
import com.signora.app.ui.simpleFactory

@Composable
fun ProgressScreen(container: AppContainer, user: User?, onSignOut: () -> Unit) {
    // Те же данные, что на главной: модули, уроки и очки.
    val vm: HomeViewModel = viewModel(factory = simpleFactory { HomeViewModel(container.lessons, container.progress) })
    val state by vm.state.collectAsStateWithLifecycle()
    val done = state.modules.sumOf { it.doneCount }
    val total = state.modules.sumOf { it.lessons.size }

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Text("Твой прогресс", style = MaterialTheme.typography.headlineSmall)

        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            StatCard("Очки", "${state.xp} XP", Modifier.weight(1f))
            StatCard("Уроки", "$done из $total", Modifier.weight(1f))
        }

        state.modules.forEach { module ->
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp)) {
                    Text(module.title, style = MaterialTheme.typography.titleMedium)
                    Spacer(Modifier.height(8.dp))
                    LinearProgressIndicator(
                        progress = { if (module.lessons.isEmpty()) 0f else module.doneCount.toFloat() / module.lessons.size },
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Spacer(Modifier.height(4.dp))
                    Text("${module.doneCount} из ${module.lessons.size}", style = MaterialTheme.typography.bodySmall)
                }
            }
        }

        user?.let {
            Text("Аккаунт: ${it.name}", color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        OutlinedButton(onClick = onSignOut, modifier = Modifier.fillMaxWidth()) { Text("Выйти") }
    }
}

@Composable
private fun StatCard(label: String, value: String, modifier: Modifier = Modifier) {
    Card(modifier) {
        Column(Modifier.padding(16.dp)) {
            Text(label, style = MaterialTheme.typography.labelLarge)
            Text(value, style = MaterialTheme.typography.headlineSmall)
        }
    }
}
