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
import com.signora.app.domain.plan.ChapterGate
import com.signora.app.domain.plan.PlanGenerator
import com.signora.app.domain.profile.UserProfile
import com.signora.app.domain.progress.ProgressSummary
import com.signora.app.ui.designsystem.UiState
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.stateIn

enum class LessonStatus {
    Done, Next, Available, ComingSoon,
    /** Уровень есть, но закрыт: глава 2 ждёт уровня «А, Б, В» или прошлого уровня (ChapterGate). */
    Locked,
}

/**
 * Буква уровня. Разные понятия держим раздельно:
 * - пройден ли урок — это статус уровня ([LessonItem.status]): один урок на все буквы;
 * - [ready] — для буквы есть учебный материал в настоящих уроках;
 * - [practised] — ученик тренировал букву перед камерой (без ИИ-проверки);
 * - проверка ИИ и «освоение» пока не существуют: распознавание не подключено,
 *   поэтому приложение нигде не называет букву проверенной или освоенной.
 */
data class LetterItem(
    val char: String,
    /** Букву можно учить: есть урок или её проверяет распознаватель. */
    val ready: Boolean,
    val practised: Boolean = false,
    val aiVerified: Boolean = false,
    /** Есть обучающее видео. Без него урок всё равно проходится. */
    val hasVideo: Boolean = false,
)

data class LessonItem(
    val id: String,
    val title: String,
    val status: LessonStatus,
    val goal: String? = null,
    /** Буквы уровня (пусто, если уровень не про дактиль). */
    val letters: List<LetterItem> = emptyList(),
) {
    /** У части букв уровня ещё нет обучающего видео (урок от этого не блокируется). */
    val partial: Boolean get() = letters.isNotEmpty() && letters.any { !it.hasVideo }
    /** Сколько букв уровня с учебным материалом. */
    val lettersReady: Int get() = letters.count { it.ready }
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
    /** Где считать обзор (в тестах — тестовый диспетчер). */
    computeDispatcher: CoroutineDispatcher = Dispatchers.Default,
) : ViewModel() {

    private val retry = MutableStateFlow(0)

    /**
     * Ошибка ловится внутри [retry]: иначе после первой ошибки поток завершался бы
     * и «Повторить» ничего не делало. Пересчёт обзора — на Dispatchers.Default, не в главном потоке.
     */
    val state: StateFlow<UiState<LearningOverview>> = retry.flatMapLatest {
        profiles.profile.flatMapLatest { profile ->
            // Изучаемый жестовый язык (не язык интерфейса!) определяет курс.
            val language = profile.signLanguageId
            val static = flow {
                val course = catalog.courseFor(language) ?: error("course not found: $language")
                val available = content.availableLessonIds(language)
                // Буква готова, если есть урок или её проверяет распознаватель; видео — отдельно.
                emit(Triple(course, available, Resources(content.materialSignIds() + content.recognizableSignIds(), content.videoSignIds())))
            }
            combine(static, log.summary(language)) { (course, available, res), summary ->
                UiState.Ready(overview(profile, course, available, summary, res.ready, res.video)) as UiState<LearningOverview>
            }
        }
            .flowOn(computeDispatcher)
            .catch { emit(UiState.Error(UiErrors.LOAD_FAILED)) }
    }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), UiState.Loading)

    fun retry() {
        retry.value++
    }

    private data class Resources(val ready: Set<String>, val video: Set<String>)

    companion object {
        /** Чистая функция: курс + прогресс → то, что видит ученик. */
        fun overview(
            profile: UserProfile,
            course: Course,
            available: Set<String>,
            summary: ProgressSummary,
            /** Жесты, которые можно учить: есть урок или распознавание. */
            materialSigns: Set<String> = emptySet(),
            /** Жесты с обучающим видео. */
            videoSigns: Set<String> = emptySet(),
        ): LearningOverview {
            val plan = PlanGenerator.build(profile, course, available, summary.completedLessonIds)
            // Уровень из букв пройден по своему уроку (или, в старой версии, по урокам всех букв).
            val (availableAll, completedAll) = PlanGenerator.levelSets(course, available, summary.completedLessonIds)
            val locked = ChapterGate.locked(course, completedAll)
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
                                // «Тренировалась» — только для букв с материалом: тренировка по заглушке
                                // (в старой версии) не говорит, что ученик видел настоящий жест.
                                val ready = l.signId in materialSigns
                                LetterItem(
                                    l.char, ready,
                                    practised = ready && (l.signId in summary.practisedSignIds || l.signId in summary.aiVerifiedSignIds),
                                    aiVerified = ready && l.signId in summary.aiVerifiedSignIds,
                                    hasVideo = l.signId in videoSigns,
                                )
                            },
                            status = when {
                                // Пройденный уровень остаётся пройденным, даже если урок сейчас недоступен.
                                ref.id in completedAll -> LessonStatus.Done
                                ref.id !in availableAll -> LessonStatus.ComingSoon
                                ref.id in locked -> LessonStatus.Locked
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
