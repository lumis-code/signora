package com.signora.app.ui.home

import com.signora.app.domain.profile.signLanguageId
import com.signora.app.data.content.LocalCourseCatalog
import com.signora.app.domain.catalog.CourseCatalog
import com.signora.app.ui.designsystem.UiErrors
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.signora.app.data.content.ContentRepository
import com.signora.app.data.profile.ProfileRepository
import com.signora.app.data.progress.AttemptLog
import com.signora.app.domain.model.Course
import com.signora.app.domain.plan.LearningPlan
import com.signora.app.domain.plan.PlanGenerator
import com.signora.app.domain.profile.UserProfile
import com.signora.app.domain.progress.ProgressSummary
import com.signora.app.ui.designsystem.UiState
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.stateIn

enum class LessonStatus { Done, Next, Available, ComingSoon }

/**
 * Буква уровня. Четыре разных понятия держим раздельно:
 * - [completed] — урок буквы пройден (сохранён в журнале);
 * - [ready] — для буквы есть учебный материал из настоящего урока (не шаблон);
 * - проверка ИИ и «мастерство» пока не существуют: ИИ-распознавание не подключено,
 *   поэтому приложение нигде не называет букву проверенной или освоенной.
 */
data class LetterItem(val char: String, val ready: Boolean, val lessonId: String = "", val completed: Boolean = false)

data class LessonItem(
    val id: String,
    val title: String,
    val status: LessonStatus,
    val goal: String? = null,
    /** Буквы уровня (пусто, если уровень не про дактиль). */
    val letters: List<LetterItem> = emptyList(),
) {
    /** Часть букв уровня ещё без учебного материала (урок идёт по шаблону). */
    val partial: Boolean get() = letters.isNotEmpty() && letters.any { !it.ready }
    /** Сколько букв уровня пройдено. */
    val lettersDone: Int get() = letters.count { it.completed }
    /** Следующая непройденная буква (или первая, если пройдены все). */
    val nextLetter: LetterItem? get() = letters.firstOrNull { !it.completed } ?: letters.firstOrNull()
}

data class ModuleItem(
    val id: String,
    val title: String,
    val description: String,
    val stub: Boolean,
    val lessons: List<LessonItem>,
    /** Номер главы (1, 2, …). */
    val number: Int = 0,
    val outcomes: List<String> = emptyList(),
) {
    val doneCount get() = lessons.count { it.status == LessonStatus.Done }
    val progress get() = if (lessons.isEmpty()) 0f else doneCount.toFloat() / lessons.size
}

/** Всё, что нужно главной и экрану прогресса. */
data class LearningOverview(
    val profile: UserProfile,
    val course: Course,
    val plan: LearningPlan,
    val summary: ProgressSummary,
    val modules: List<ModuleItem>,
    val nextLesson: LessonItem?,
) {
    val dailyProgress: Float get() = (summary.todayMinutes.toFloat() / profile.dailyGoal.minutes).coerceIn(0f, 1f)
    val dailyGoalReached: Boolean get() = summary.todayMinutes >= profile.dailyGoal.minutes

    /** Текущая глава: где следующий уровень, иначе стартовая глава плана. */
    val currentChapter: ModuleItem?
        get() = modules.firstOrNull { m -> m.lessons.any { it.status == LessonStatus.Next } }
            ?: modules.firstOrNull { it.id == plan.startModule.id }

    /** Глава и номер уровня по id урока. */
    fun locate(levelId: String): Pair<ModuleItem, Int>? =
        modules.firstNotNullOfOrNull { m -> m.lessons.indexOfFirst { it.id == levelId }.takeIf { it >= 0 }?.let { m to it } }
}

@OptIn(ExperimentalCoroutinesApi::class)
class HomeViewModel(
    profiles: ProfileRepository,
    private val content: ContentRepository,
    log: AttemptLog,
    /** Каталог языков и курсов (сейчас локальный, позже серверный). */
    private val catalog: CourseCatalog = LocalCourseCatalog(content),
) : ViewModel() {

    private val retry = MutableStateFlow(0)

    val state: StateFlow<UiState<LearningOverview>> = retry.flatMapLatest {
        profiles.profile.flatMapLatest { profile ->
            // Изучаемый жестовый язык (не язык интерфейса!) определяет курс.
            val language = profile.signLanguageId
            val static = flow {
                val course = catalog.courseFor(language) ?: error("course not found: $language")
                val available = content.availableLessonIds(language)
                // Жесты в настоящих файлах уроков: по ним видно, какие буквы уже можно выучить.
                val real = content.realLessonIds()
                val signs = course.modules.flatMap { it.lessons }.flatMap { it.letters }.map { it.lessonId }.filter { it in real }
                    .associateWith { id -> content.lesson(id)?.exercises?.flatMap { it.signIds }.orEmpty().toSet() }
                emit(Triple(course, available, signs))
            }
            combine(static, log.summary(language)) { (course, available, signs), summary ->
                UiState.Ready(overview(profile, course, available, summary, signs)) as UiState<LearningOverview>
            }
        }
    }
        .catch { emit(UiState.Error(UiErrors.LOAD_FAILED)) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), UiState.Loading)

    fun retry() {
        retry.value++
    }

    companion object {
        /** Чистая функция: курс + прогресс → то, что видит ученик. */
        fun overview(
            profile: UserProfile,
            course: Course,
            available: Set<String>,
            summary: ProgressSummary,
            /** id урока буквы → жесты в его настоящем файле (для готовности букв). */
            lessonSigns: Map<String, Set<String>> = emptyMap(),
        ): LearningOverview {
            val plan = PlanGenerator.build(profile, course, available, summary.completedLessonIds)
            // Уровни из букв: доступен, если есть хоть одна буква; пройден, когда пройдены все три.
            val (availableAll, completedAll) = PlanGenerator.levelSets(course, available, summary.completedLessonIds)
            val modules = course.modules.mapIndexed { index, m ->
                ModuleItem(
                    id = m.id,
                    title = m.title,
                    description = m.description,
                    stub = m.stub,
                    number = index + 1,
                    outcomes = m.outcomes,
                    lessons = m.lessons.map { ref ->
                        LessonItem(
                            id = ref.id,
                            title = ref.title,
                            goal = ref.goal,
                            letters = ref.letters.map { l ->
                                LetterItem(l.char, l.signId in lessonSigns[l.lessonId].orEmpty(), l.lessonId, l.lessonId in summary.completedLessonIds)
                            },
                            status = when {
                                ref.id !in availableAll -> LessonStatus.ComingSoon
                                ref.id in completedAll -> LessonStatus.Done
                                ref.id == plan.nextLessonId -> LessonStatus.Next
                                else -> LessonStatus.Available
                            },
                        )
                    },
                )
            }
            val next = modules.flatMap { it.lessons }.firstOrNull { it.status == LessonStatus.Next }
            return LearningOverview(profile, course, plan, summary, modules, next)
        }
    }
}
