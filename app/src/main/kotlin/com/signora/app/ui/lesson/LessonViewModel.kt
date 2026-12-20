package com.signora.app.ui.lesson

import androidx.lifecycle.SavedStateHandle
import com.signora.app.domain.model.LessonStage
import com.signora.app.domain.model.LevelInfo
import com.signora.app.domain.model.LevelLessonBuilder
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
import com.signora.app.domain.plan.ChapterGate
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
        /** Этап урока уровня (null — обычный урок). */
        val stage: LessonStage? = null,
        /** После неудачи у камеры можно сразу попробовать ещё раз. */
        val canRetry: Boolean = false,
        val level: LevelInfo? = null,
    ) : LessonUi

    /** [award] = null, пока прохождение записывается (доли секунды). */
    data class Finished(
        val lesson: Lesson,
        val result: LessonResult,
        val isReview: Boolean,
        val award: ReplayXp.Award? = null,
        /** Достижения, открытые этим уроком (показываем плашкой на итоге, без диалога). */
        val newAchievements: List<AchievementDef> = emptyList(),
        /**
         * Этим прохождением открылась глава 2 (первый раз пройден уровень «А, Б, В»):
         * после итога показываем экран «Новая глава открыта!».
         */
        val chapterUnlocked: Boolean = false,
        /** XP за это прохождение умножены (бонус за первый уровень главы 2). */
        val xpMultiplier: Int = 1,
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
    /**
     * Хранит зерно порядка заданий: при повороте экрана и возврате в приложение
     * вопросы и варианты не перемешиваются заново.
     */
    private val savedState: SavedStateHandle = SavedStateHandle(),
    /** Для тестов: фиксированное зерно. */
    private val fixedSeed: Long? = null,
) : ViewModel() {

    private val seed: Long = fixedSeed ?: savedState.get<Long>(SEED_KEY) ?: kotlin.random.Random.nextLong().also { savedState[SEED_KEY] = it }

    private val _ui = MutableStateFlow<LessonUi>(LessonUi.Loading)
    val ui: StateFlow<LessonUi> = _ui

    @Volatile private var session: LessonSession? = null
    private var baseLesson: Lesson? = null
    /** Старые уроки отдельных букв этого уровня (чтобы не дать XP дважды). */
    private var legacyIds: Set<String> = emptySet()
    /**
     * Жесты, которые распознаватель реально проверяет. Для остальных камера — тренировка без ИИ:
     * иначе распознаватель засчитал бы незнакомый жест без проверки.
     */
    private var recognizable: Set<String> = emptySet()
    /** Пишется в главном потоке, читается и в потоке камеры ([onFrame]). */
    @Volatile private var step = 0
    @Volatile private var checking = false
    /** Модель распознавания не загрузилась: до конца урока камера — тренировка без ИИ. */
    private var aiLost = false

    init {
        viewModelScope.launch {
            val lesson = content.lesson(lessonId)
            if (lesson == null || lesson.exercises.isEmpty()) {
                _ui.value = LessonUi.NotFound(lessonId)
            } else {
                baseLesson = lesson
                recognizable = content.recognizableSignIds()
                legacyIds = content.course(lesson.language)?.let { c -> LevelLessonBuilder.findLevel(c, lessonId)?.first }
                    ?.let { LevelLessonBuilder.legacyIds(it) }.orEmpty()
                begin(lesson)
            }
        }
    }

    private fun begin(lesson: Lesson, attemptSeed: Long = seed) {
        // NonCancellable: попытка записывается, даже если ученик сразу закрыл урок.
        session = LessonSession(lesson, attemptSeed, onAttempt = { attempt -> viewModelScope.launch(NonCancellable) { log.record(attempt) } })
        publish()
    }

    fun answer(answer: Answer) {
        val s = session ?: return
        if (s.isFinished || s.lastGrade != null) return
        val exercise = s.current ?: return
        s.answer(answer)
        // «Посмотри и запомни» не проверяется: сразу к следующему заданию, без панели ответа.
        // Камера, где проверка жеста недоступна: «Дальше» — просто следующее задание (ничего не засчитано).
        val unavailableSkip = exercise is Exercise.Practice && !exercise.selfPractice && answer == Answer.Skip
        if (!exercise.graded || unavailableSkip) next() else publish()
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

    /**
     * Кадр с камеры, фоновый поток. Шаг запоминаем до распознавания: если ученик за это время
     * нажал «Пропустить» и перешёл дальше, итог камеры относится к прошлому заданию и не засчитывается новому.
     */
    fun onFrame(bitmap: Bitmap, timestampMs: Long, rotationDegrees: Int = 0) {
        if (!checking) return
        val frameStep = step
        val frameSession = session
        val outcome = signCheck.onFrame(bitmap, timestampMs, rotationDegrees) ?: return
        viewModelScope.launch {
            if (step != frameStep || session !== frameSession || !checking) return@launch
            checking = false
            when (outcome) {
                is SignCheck.Outcome.Result -> answer(Answer.Camera(outcome.check))
                SignCheck.Outcome.AiUnavailable -> aiUnavailable()
            }
        }
    }

    /**
     * Модель жеста не загрузилась: проверить жест нечем. Попытка не записывается, задание
     * и дальше камера в уроке становятся тренировкой без ИИ — жест не попадёт в «проверено ИИ».
     */
    private fun aiUnavailable() {
        aiLost = true
        publish()
    }

    /** Камера не засчитала жест: попробовать сразу ещё раз (та же буква, следующая попытка). */
    fun retryPractice() {
        val s = session ?: return
        if (!s.retryNow()) return
        step++
        publish()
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
        begin(review, seed + 1)
    }

    private var finishedSession: LessonSession? = null

    private fun finish(s: LessonSession) {
        if (finishedSession === s) return
        finishedSession = s
        val result = s.result()
        val isReview = s.lesson.id.endsWith(LessonResult.REVIEW_SUFFIX)
        // Итог показываем по уроку этой попытки (порядок и варианты — как их видел ученик).
        val multiplier = if (isReview) 1 else ChapterGate.xpMultiplier(result.lessonId)
        val finished = LessonUi.Finished(if (isReview) baseLesson ?: s.lesson else s.lesson, result, isReview, xpMultiplier = multiplier)
        _ui.value = finished
        // NonCancellable: если ученик сразу закроет экран итога, прохождение всё равно запишется.
        viewModelScope.launch(NonCancellable) {
            val award = log.finishLesson(
                LessonRun(
                    lessonId = result.lessonId,
                    language = result.language,
                    startedAtMs = result.startedAtMs,
                    finishedAtMs = result.finishedAtMs,
                    // Бонус x2 действует только на первое прохождение: повтор и так даёт 0 (ReplayXp).
                    xp = result.xp * multiplier,
                    correctFirstTry = result.correctFirstTry,
                    graded = result.graded,
                    legacyIds = if (isReview) emptySet() else legacyIds,
                ),
            )
            // Сначала запись прохождения (выше), потом проверка достижений по уже записанным данным.
            val unlocked = achievements?.let { repo -> runCatching { repo.evaluate() }.getOrDefault(emptyList()) }.orEmpty()
            val opened = !isReview && result.lessonId == ChapterGate.GATE_LEVEL && award.kind == ReplayXp.Kind.First
            if (_ui.value === finished) _ui.value = finished.copy(award = award, newAchievements = unlocked, chapterUnlocked = opened)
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
            aiCheck = signCheck.aiConnected && !aiLost && ex.signIds.firstOrNull() in recognizable,
            canRetry = s.canRetryNow,
            xp = s.earnedXp,
            stage = s.currentStage,
            level = s.lesson.level,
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
        signCheck.close()
    }

    private companion object {
        const val SEED_KEY = "lesson_seed"
    }
}
