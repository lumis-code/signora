package com.signora.app.ui.lesson

import com.signora.app.domain.model.LetterLessonTemplate
import com.signora.app.domain.achievements.AchievementDef
import com.signora.app.data.achievements.AchievementRepository
import android.graphics.Bitmap
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.signora.app.data.content.ContentRepository
import com.signora.app.data.progress.AttemptLog
import com.signora.app.domain.model.Exercise
import com.signora.app.domain.model.Lesson
import com.signora.app.domain.progress.LessonRun
import com.signora.app.domain.session.Answer
import com.signora.app.domain.session.Grade
import com.signora.app.domain.session.LessonResult
import com.signora.app.domain.session.LessonSession
import com.signora.app.domain.session.ReplayXp
import com.signora.app.recognition.SignCheck
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.launch

/** Что показывает экран урока. */
sealed interface LessonUi {
    data object Loading : LessonUi
    data class NotFound(val lessonId: String) : LessonUi

    data class Playing(
        val lesson: Lesson,
        val exercise: Exercise,
        /** Номер показа задания: меняется на каждом шаге, сбрасывает локальное состояние экрана. */
        val step: Int,
        val done: Int,
        val total: Int,
        val retryRound: Boolean,
        /** null = ждём ответ; иначе ответ проверен, показываем объяснение. */
        val grade: Grade?,
        /** Камера ждёт жест (только для Practice). */
        val checking: Boolean,
        /** Подключена ли ИИ-проверка жеста (иначе Practice — только тренировка). */
        val aiCheck: Boolean,
        val xp: Int,
    ) : LessonUi

    /** [award] = null, пока прохождение записывается (доли секунды). */
    data class Finished(
        val lesson: Lesson,
        val result: LessonResult,
        val isReview: Boolean,
        val award: ReplayXp.Award? = null,
        /** Достижения, открытые этим уроком (показываем плашкой на итоге, без диалога). */
        val newAchievements: List<AchievementDef> = emptyList(),
        /** Урок одной буквы алфавита: её символ (итог «Буква пройдена», а не «Уровень пройден»). */
        val letter: String? = null,
    ) : LessonUi
}

class LessonViewModel(
    private val lessonId: String,
    private val content: ContentRepository,
    private val log: AttemptLog,
    /** Проверка жеста камерой: адаптер над SignRecognizer Алихана. */
    private val signCheck: SignCheck,
    /** Достижения: проверяются после записи прохождения. */
    private val achievements: AchievementRepository? = null,
) : ViewModel() {

    private val _ui = MutableStateFlow<LessonUi>(LessonUi.Loading)
    val ui: StateFlow<LessonUi> = _ui

    private var session: LessonSession? = null
    private var baseLesson: Lesson? = null
    /** Буква, если это урок одной буквы алфавита. */
    private var letter: String? = null
    private var step = 0
    @Volatile private var checking = false

    init {
        viewModelScope.launch {
            val lesson = content.lesson(lessonId)
            if (lesson == null || lesson.exercises.isEmpty()) {
                _ui.value = LessonUi.NotFound(lessonId)
            } else {
                baseLesson = lesson
                letter = content.course(lesson.language)?.let { LetterLessonTemplate.find(it, lessonId)?.first?.char }
                begin(lesson)
            }
        }
    }

    private fun begin(lesson: Lesson) {
        session = LessonSession(lesson, onAttempt = { attempt -> viewModelScope.launch { log.record(attempt) } })
        publish()
    }

    fun answer(answer: Answer) {
        val s = session ?: return
        if (s.isFinished || s.lastGrade != null) return
        val exercise = s.current ?: return
        s.answer(answer)
        // «Посмотри и запомни» не проверяется: сразу к следующему заданию, без панели ответа.
        if (!exercise.graded) next() else publish()
    }

    /**
     * Следующее задание. Быстрое двойное нажатие «Продолжить» раньше пропускало задание,
     * а в конце урока записывало его дважды (двойное XP). Теперь второй вызов ничего не делает.
     */
    fun next() {
        val s = session ?: return
        if (s.isFinished || s.lastGrade == null) return
        s.next()
        step++
        if (s.isFinished) finish(s) else publish()
    }

    // --- камера (Practice) ---

    fun startCheck() {
        val ex = session?.current as? Exercise.Practice ?: return
        signCheck.start(ex.signId)
        checking = true
        publish()
    }

    /** Кадр с камеры, фоновый поток. */
    fun onFrame(bitmap: Bitmap, timestampMs: Long) {
        if (!checking) return
        val result = signCheck.onFrame(bitmap, timestampMs) ?: return
        checking = false
        viewModelScope.launch { answer(Answer.Camera(result)) }
    }

    /** Тренировка без ИИ-проверки: «Я потренировался». */
    fun practiced() {
        answer(Answer.Practiced)
    }

    fun skipCheck() {
        signCheck.stop()
        checking = false
        answer(Answer.Skip)
    }

    // --- итог ---

    /** «Повторить ошибки»: короткий урок из заданий, где были ошибки. */
    fun reviewMistakes() {
        val finished = _ui.value as? LessonUi.Finished ?: return
        val review = finished.result.mistakesLesson(finished.lesson) ?: return
        if (session?.lesson?.id == review.id && session?.isFinished == false) return
        step++
        begin(review)
    }

    private var finishedSession: LessonSession? = null

    private fun finish(s: LessonSession) {
        if (finishedSession === s) return
        finishedSession = s
        val result = s.result()
        val isReview = s.lesson.id.endsWith(LessonResult.REVIEW_SUFFIX)
        val finished = LessonUi.Finished(baseLesson ?: s.lesson, result, isReview, letter = letter)
        _ui.value = finished
        // NonCancellable: если ученик сразу закроет экран итога, прохождение всё равно запишется.
        viewModelScope.launch(NonCancellable) {
            val award = log.finishLesson(
                LessonRun(
                    lessonId = result.lessonId,
                    language = result.language,
                    startedAtMs = result.startedAtMs,
                    finishedAtMs = result.finishedAtMs,
                    xp = result.xp,
                    correctFirstTry = result.correctFirstTry,
                    graded = result.graded,
                ),
            )
            // Сначала запись прохождения (выше), потом проверка достижений по уже записанным данным.
            val unlocked = achievements?.let { repo -> runCatching { repo.evaluate() }.getOrDefault(emptyList()) }.orEmpty()
            if (_ui.value === finished) _ui.value = finished.copy(award = award, newAchievements = unlocked)
        }
    }

    private fun publish() {
        val s = session ?: return
        val ex = s.current ?: return
        _ui.value = LessonUi.Playing(
            lesson = s.lesson,
            exercise = ex,
            step = step,
            done = s.done,
            total = s.total,
            retryRound = s.isRetryRound,
            grade = s.lastGrade,
            checking = checking,
            aiCheck = signCheck.aiConnected,
            xp = s.earnedXp,
        )
    }

    /**
     * Плашка на итоге урока показана — это и есть уведомление, на главной не повторяем.
     * Если ученик ушёл раньше, чем увидел её, достижение покажется на главной.
     */
    fun achievementsShown(ids: List<String>) {
        viewModelScope.launch(NonCancellable) { achievements?.markNoticed(ids) }
    }

    override fun onCleared() {
        signCheck.stop()
    }
}
