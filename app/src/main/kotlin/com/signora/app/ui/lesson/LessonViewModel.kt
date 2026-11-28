package com.signora.app.ui.lesson

import android.graphics.Bitmap
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.signora.app.data.lesson.Exercise
import com.signora.app.data.lesson.Lesson
import com.signora.app.data.lesson.LessonRepository
import com.signora.app.data.progress.ProgressRepository
import com.signora.recognition.FrameInput
import com.signora.recognition.SignRecognizer
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** Что происходит с текущим упражнением. */
sealed interface Answer {
    data object None : Answer
    data class Picked(val option: String, val correct: Boolean) : Answer
    /** Камера смотрит, распознаватель ещё не решил. */
    data object Recognizing : Answer
    data class Recognized(val passed: Boolean, val hint: String?) : Answer
    data object Skipped : Answer
}

data class LessonState(
    val loading: Boolean = true,
    val lesson: Lesson? = null,
    val index: Int = 0,
    val answer: Answer = Answer.None,
    val correctCount: Int = 0,
    val finished: Boolean = false,
    val earnedXp: Int = 0,
) {
    val exercise: Exercise? get() = lesson?.exercises?.getOrNull(index)
    val total: Int get() = lesson?.exercises?.size ?: 0
    val canContinue: Boolean
        get() = answer is Answer.Picked || answer is Answer.Recognized || answer is Answer.Skipped
}

class LessonViewModel(
    private val lessonId: String,
    private val lessons: LessonRepository,
    private val progress: ProgressRepository,
    /** Распознаватель приходит снаружи (RecognizerProvider), экран не знает, какой он. */
    private val recognizer: SignRecognizer,
) : ViewModel() {

    private val _state = MutableStateFlow(LessonState())
    val state: StateFlow<LessonState> = _state

    init {
        viewModelScope.launch {
            val lesson = lessons.lesson(lessonId)
            _state.value = LessonState(loading = false, lesson = lesson, finished = lesson?.exercises.isNullOrEmpty())
        }
    }

    fun pick(option: String) {
        val ex = _state.value.exercise as? Exercise.WatchAndPick ?: return
        if (_state.value.answer != Answer.None) return
        val correct = option == ex.answer
        _state.update {
            it.copy(answer = Answer.Picked(option, correct), correctCount = it.correctCount + if (correct) 1 else 0)
        }
    }

    /** Ученик нажал «Начать»: камера включена, ждём жест. */
    fun startRecognition() {
        val ex = _state.value.exercise as? Exercise.RepeatOnCamera ?: return
        recognizer.start(ex.signId)
        _state.update { it.copy(answer = Answer.Recognizing) }
    }

    /** Вызывается из камеры для каждого кадра (в фоновом потоке). */
    fun onFrame(bitmap: Bitmap, timestampMs: Long) {
        if (_state.value.answer != Answer.Recognizing) return
        recognizer.submit(FrameInput(timestampMs, bitmap))
        val result = recognizer.result() ?: return
        recognizer.stop()
        _state.update {
            if (it.answer != Answer.Recognizing) it
            else it.copy(
                answer = Answer.Recognized(result.passed, result.hint),
                correctCount = it.correctCount + if (result.passed) 1 else 0,
            )
        }
    }

    /** Нет камеры или ученик не может сейчас показать жест. */
    fun skip() {
        recognizer.stop()
        _state.update { it.copy(answer = Answer.Skipped) }
    }

    fun next() {
        val s = _state.value
        if (s.index + 1 < s.total) {
            _state.value = s.copy(index = s.index + 1, answer = Answer.None)
        } else {
            val xp = s.correctCount * XP_PER_EXERCISE
            _state.value = s.copy(finished = true, earnedXp = xp)
            viewModelScope.launch { progress.completeLesson(lessonId, xp) }
        }
    }

    override fun onCleared() {
        recognizer.stop()
    }

    private companion object {
        const val XP_PER_EXERCISE = 10
    }
}
