package com.signora.app.ui.lesson

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.EmojiEvents
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.signora.app.AppContainer
import com.signora.app.data.lesson.Exercise
import com.signora.app.data.lesson.hasVideo
import com.signora.app.recognition.RecognizerProvider
import com.signora.app.ui.camera.SignCameraView
import com.signora.app.ui.simpleFactory
import com.signora.app.ui.theme.SuccessColor

@Composable
fun LessonScreen(container: AppContainer, lessonId: String, onClose: () -> Unit) {
    val appContext = LocalContext.current.applicationContext
    val vm: LessonViewModel = viewModel(
        key = "lesson-$lessonId",
        factory = simpleFactory {
            LessonViewModel(lessonId, container.lessons, container.progress, RecognizerProvider.create(appContext))
        },
    )
    val state by vm.state.collectAsStateWithLifecycle()

    Column(Modifier.fillMaxSize().padding(16.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onClose) { Icon(Icons.Filled.Close, contentDescription = "Закрыть") }
            LinearProgressIndicator(
                progress = {
                    if (state.total == 0) 0f
                    else (state.index + if (state.canContinue || state.finished) 1 else 0).toFloat() / state.total
                },
                modifier = Modifier.weight(1f).padding(horizontal = 8.dp),
            )
        }
        Spacer(Modifier.height(16.dp))

        when {
            state.loading -> Box(Modifier.fillMaxSize(), Alignment.Center) { CircularProgressIndicator() }
            state.lesson == null -> Message("Урок не найден", onClose)
            state.finished -> Finished(state, onClose)
            else -> {
                Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) {
                    when (val ex = state.exercise) {
                        is Exercise.WatchAndPick -> WatchAndPick(ex, state.answer, vm::pick)
                        is Exercise.RepeatOnCamera -> RepeatOnCamera(ex, state.answer, vm)
                        null -> Unit
                    }
                }
                Feedback(state.answer)
                Button(
                    onClick = vm::next,
                    enabled = state.canContinue,
                    modifier = Modifier.fillMaxWidth().height(52.dp),
                ) { Text("Продолжить") }
            }
        }
    }
}

/** Видео жеста. Пока видео нет ("placeholder"), показываем серый блок. */
@Composable
private fun SignVideo(exercise: Exercise) {
    Box(
        Modifier
            .fillMaxWidth()
            .aspectRatio(16f / 10f)
            .clip(RoundedCornerShape(16.dp))
            .background(Color(0xFFDDDDDD)),
        contentAlignment = Alignment.Center,
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Icon(Icons.Filled.PlayArrow, null, Modifier.size(48.dp), tint = Color.Gray)
            Text(
                if (exercise.hasVideo) "Видео: ${exercise.video}" else "Видео жеста скоро появится",
                color = Color.DarkGray,
            )
        }
    }
}

@Composable
private fun WatchAndPick(ex: Exercise.WatchAndPick, answer: Answer, onPick: (String) -> Unit) {
    Text("Какой это жест?", style = MaterialTheme.typography.titleLarge)
    Spacer(Modifier.height(12.dp))
    SignVideo(ex)
    Spacer(Modifier.height(16.dp))
    val picked = (answer as? Answer.Picked)?.option
    ex.options.forEach { option ->
        val border = when {
            picked == null -> null
            option == ex.answer -> BorderStroke(2.dp, SuccessColor)
            option == picked -> BorderStroke(2.dp, MaterialTheme.colorScheme.error)
            else -> null
        }
        OutlinedButton(
            onClick = { onPick(option) },
            enabled = picked == null,
            border = border ?: BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
            modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp).height(56.dp),
        ) { Text(option, style = MaterialTheme.typography.titleMedium) }
    }
}

@Composable
private fun RepeatOnCamera(ex: Exercise.RepeatOnCamera, answer: Answer, vm: LessonViewModel) {
    Text("Повтори жест", style = MaterialTheme.typography.titleLarge)
    ex.mascotHint?.let {
        Spacer(Modifier.height(4.dp))
        Text(it, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
    Spacer(Modifier.height(12.dp))
    SignVideo(ex)
    Spacer(Modifier.height(12.dp))
    // Место интеграции распознавания: камера отдаёт кадры, LessonViewModel передаёт их в SignRecognizer.
    SignCameraView(
        analyzing = answer == Answer.Recognizing,
        onFrame = vm::onFrame,
        modifier = Modifier
            .fillMaxWidth()
            .aspectRatio(3f / 4f)
            .clip(RoundedCornerShape(16.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant),
    )
    Spacer(Modifier.height(12.dp))
    when (answer) {
        Answer.None -> Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onClick = vm::startRecognition, modifier = Modifier.weight(1f)) { Text("Я готов") }
            TextButton(onClick = vm::skip) { Text("Не могу сейчас") }
        }
        Answer.Recognizing -> Row(verticalAlignment = Alignment.CenterVertically) {
            CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
            Spacer(Modifier.size(8.dp))
            Text("Смотрю на жест…", Modifier.weight(1f))
            TextButton(onClick = vm::skip) { Text("Пропустить") }
        }
        else -> Unit
    }
}

@Composable
private fun Feedback(answer: Answer) {
    val (text, color) = when (answer) {
        is Answer.Picked -> if (answer.correct) "Верно!" to SuccessColor else "Почти! Правильный ответ отмечен зелёным" to MaterialTheme.colorScheme.error
        is Answer.Recognized -> if (answer.passed) "Отлично, жест засчитан!" to SuccessColor
            else (answer.hint ?: "Попробуй ещё раз позже") to MaterialTheme.colorScheme.error
        Answer.Skipped -> "Пропустили. Вернёмся к этому жесту позже" to MaterialTheme.colorScheme.onSurfaceVariant
        else -> return
    }
    Text(text, color = color, style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(vertical = 12.dp))
}

@Composable
private fun Finished(state: LessonState, onClose: () -> Unit) {
    Column(
        Modifier.fillMaxSize(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Icon(Icons.Filled.EmojiEvents, null, Modifier.size(96.dp), tint = MaterialTheme.colorScheme.primary)
        Spacer(Modifier.height(16.dp))
        Text("Урок пройден!", style = MaterialTheme.typography.headlineMedium)
        Spacer(Modifier.height(8.dp))
        Text(
            "Верно: ${state.correctCount} из ${state.total}\n+${state.earnedXp} XP",
            textAlign = TextAlign.Center,
            style = MaterialTheme.typography.titleMedium,
        )
        Spacer(Modifier.height(24.dp))
        Button(onClick = onClose, modifier = Modifier.fillMaxWidth().height(52.dp)) { Text("К урокам") }
    }
}

@Composable
private fun Message(text: String, onClose: () -> Unit) {
    Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
        Text(text, style = MaterialTheme.typography.titleMedium)
        Spacer(Modifier.height(16.dp))
        Button(onClick = onClose) { Text("Назад") }
    }
}
