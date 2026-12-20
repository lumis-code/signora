package com.signora.app.ui.onboarding

import com.signora.app.domain.model.SignLanguage
import com.signora.app.domain.profile.signLanguageId
import com.signora.app.data.content.LocalCourseCatalog
import com.signora.app.domain.catalog.CourseCatalog
import com.signora.app.ui.designsystem.UiErrors
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.signora.app.data.auth.AuthRepository
import com.signora.app.data.content.ContentRepository
import com.signora.app.data.profile.ProfileRepository
import com.signora.app.data.reminder.Reminders
import com.signora.app.domain.model.Course
import com.signora.app.domain.placement.PlacementTest
import com.signora.app.domain.plan.LearningPlan
import com.signora.app.domain.plan.PlanGenerator
import com.signora.app.domain.profile.DailyGoal
import com.signora.app.domain.profile.LearningGoal
import com.signora.app.domain.profile.ReminderTime
import com.signora.app.domain.profile.SelfLevel
import com.signora.app.domain.profile.UserProfile
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** Шаги онбординга. Необязательные можно пропустить. */
enum class OnboardingStep(val optional: Boolean) {
    /** Экран 1: знакомство с Signify. */
    WELCOME(false),
    /** Экран 2: язык интерфейса (предложен язык телефона, можно сменить). */
    APP_LANGUAGE(false),
    /** Экран 3: изучаемый жестовый язык. */
    SIGN_LANGUAGE(false),
    GOAL(true), LEVEL(true), DAILY(false), REMINDER(true), PLACEMENT(true), PLAN(false)
}

/** Состояние теста уровня на экране. */
data class PlacementUi(
    val test: PlacementTest,
    val picked: String? = null,
    val revealed: Boolean = false,
    /** Версия, чтобы Compose перерисовал экран после изменения теста. */
    val tick: Int = 0,
)

data class OnboardingState(
    val step: OnboardingStep = OnboardingStep.WELCOME,
    /** Направление последнего перехода: вперёд — экран уезжает влево, назад — вправо. */
    val forward: Boolean = true,
    val profile: UserProfile = UserProfile(),
    val placement: PlacementUi? = null,
    val placementLoading: Boolean = false,
    /** В курсе пока слишком мало уроков для теста уровня. */
    val placementUnavailable: Boolean = false,
    val course: Course? = null,
    val plan: LearningPlan? = null,
    val error: String? = null,
) {
    /** Шаги, которые реально покажем (тест уровня только не новичкам). */
    val steps: List<OnboardingStep>
        get() = OnboardingStep.entries.filter {
            it != OnboardingStep.PLACEMENT || (profile.selfLevel != null && profile.selfLevel != SelfLevel.NEW)
        }
    val stepNumber: Int get() = steps.indexOf(step)
}

class OnboardingViewModel(
    private val profiles: ProfileRepository,
    private val content: ContentRepository,
    private val auth: AuthRepository,
    private val reminders: Reminders?,
    private val clock: () -> Long = System::currentTimeMillis,
    private val catalog: CourseCatalog = LocalCourseCatalog(content),
) : ViewModel() {

    private val _state = MutableStateFlow(OnboardingState())
    val state: StateFlow<OnboardingState> = _state

    /** Только доступный язык: у «Скоро» курса ещё нет. */
    fun selectSignLanguage(language: SignLanguage) {
        if (language.available) edit { it.copy(languageCode = language.id) }
    }
    fun selectGoal(goal: LearningGoal) = edit { it.copy(goal = goal) }
    fun selectLevel(level: SelfLevel) = edit { it.copy(selfLevel = level) }
    fun selectDaily(goal: DailyGoal) = edit { it.copy(dailyGoal = goal) }
    fun selectReminder(time: ReminderTime?) = edit { it.copy(reminder = time) }

    /** Пропустить шаг: сбрасываем его ответ и идём дальше. */
    fun skip() {
        when (_state.value.step) {
            OnboardingStep.GOAL -> edit { it.copy(goal = null) }
            OnboardingStep.LEVEL -> edit { it.copy(selfLevel = null) }
            OnboardingStep.REMINDER -> edit { it.copy(reminder = null) }
            OnboardingStep.PLACEMENT -> edit { it.copy(placement = null) }
            else -> Unit
        }
        next()
    }

    /** Время последнего перехода: двойное нажатие «Дальше» не должно перескакивать шаг. */
    private var lastMoveMs = 0L
    private fun canMove(): Boolean {
        val now = clock()
        if (now - lastMoveMs < MOVE_GUARD_MS) return false
        lastMoveMs = now
        return true
    }

    fun next() {
        val s = _state.value
        val steps = s.steps
        val nextStep = steps.getOrNull(steps.indexOf(s.step) + 1) ?: return
        if (!canMove()) return
        _state.update { it.copy(step = nextStep, forward = true) }
        if (nextStep == OnboardingStep.PLAN) buildPlan()
    }

    fun back() {
        val s = _state.value
        val prev = s.steps.getOrNull(s.steps.indexOf(s.step) - 1) ?: return
        if (!canMove()) return
        _state.update { it.copy(step = prev, forward = false, placement = if (prev == OnboardingStep.PLACEMENT) null else it.placement) }
    }

    // --- тест уровня ---

    fun startPlacement() {
        _state.update { it.copy(placementLoading = true, error = null) }
        viewModelScope.launch {
            val course = catalog.courseFor(_state.value.profile.signLanguageId)
            if (course == null) {
                _state.update { it.copy(placementLoading = false, error = UiErrors.COURSE_NOT_FOUND) }
                return@launch
            }
            val lessons = course.modules.flatMap { it.lessons }.mapNotNull { content.lesson(it.id) }
            val test = PlacementTest(course, lessons)
            if (!test.isMeaningful) {
                _state.update { it.copy(placementLoading = false, course = course, placementUnavailable = true) }
                return@launch
            }
            _state.update { it.copy(placementLoading = false, course = course, placement = PlacementUi(test)) }
        }
    }

    fun pickPlacement(option: String) {
        val ui = _state.value.placement ?: return
        if (ui.revealed) return
        ui.test.answer(option)
        _state.update { it.copy(placement = ui.copy(picked = option, revealed = true, tick = ui.tick + 1)) }
    }

    fun continuePlacement() {
        val ui = _state.value.placement ?: return
        if (ui.test.isFinished) finishPlacement()
        else _state.update { it.copy(placement = ui.copy(picked = null, revealed = false, tick = ui.tick + 1)) }
    }

    private fun finishPlacement() {
        val ui = _state.value.placement ?: return
        edit { it.copy(placement = ui.test.result(clock())) }
        next()
    }

    // --- план и завершение ---

    private fun buildPlan() {
        viewModelScope.launch {
            val profile = _state.value.profile
            val course = _state.value.course ?: catalog.courseFor(profile.signLanguageId)
            if (course == null) {
                _state.update { it.copy(error = UiErrors.COURSE_NOT_FOUND) }
                return@launch
            }
            val plan = PlanGenerator.build(
                profile, course,
                availableLessonIds = content.availableLessonIds(profile.signLanguageId),
                completedLessonIds = emptySet(),
            )
            _state.update { it.copy(course = course, plan = plan, error = null) }
        }
    }

    /** Сохранение уже идёт: второе нажатие «Начать» не сохраняет профиль и не уходит с экрана дважды. */
    private var finishing = false

    /** Сохранить профиль. [asGuest]: без аккаунта, войти можно позже. */
    fun finish(asGuest: Boolean, onDone: () -> Unit) {
        if (finishing) return
        finishing = true
        viewModelScope.launch {
            try {
                val profile = _state.value.profile.copy(onboardingCompleted = true)
                profiles.update { profile }
                reminders?.schedule(profile.reminder)
                if (asGuest) auth.continueAsGuest()
            } catch (e: Throwable) {
                // Не сохранилось: можно нажать ещё раз.
                finishing = false
                throw e
            }
            onDone()
        }
    }

    private fun edit(change: (UserProfile) -> UserProfile) = _state.update { it.copy(profile = change(it.profile)) }
}

/** Защита от двойного нажатия «Дальше» (короче анимации перехода в 250 мс). */
private const val MOVE_GUARD_MS = 200L
