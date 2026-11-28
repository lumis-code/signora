package com.signora.app.ui.home

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.signora.app.data.course.Course
import com.signora.app.data.course.CourseCatalog
import com.signora.app.data.lesson.LessonRepository
import com.signora.app.data.progress.ProgressRepository
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.stateIn

enum class LessonStatus { Available, Done, ComingSoon }

data class LessonItem(val id: String, val title: String, val status: LessonStatus)

data class ModuleItem(val id: String, val title: String, val description: String, val lessons: List<LessonItem>) {
    val doneCount get() = lessons.count { it.status == LessonStatus.Done }
}

data class HomeState(
    val courseTitle: String = "",
    val xp: Int = 0,
    val modules: List<ModuleItem> = emptyList(),
    val loading: Boolean = true,
)

class HomeViewModel(
    private val lessons: LessonRepository,
    progress: ProgressRepository,
    private val course: Course = CourseCatalog.courses.first(),
) : ViewModel() {

    /** Названия уроков, которые реально есть в приложении (id → title). */
    private val lessonTitles = flow {
        val ids = lessons.availableLessonIds()
        emit(ids.associateWith { id -> lessons.lesson(id)?.title ?: id })
    }

    val state: StateFlow<HomeState> = combine(lessonTitles, progress.progress) { titles, prog ->
        HomeState(
            courseTitle = course.title,
            xp = prog.xp,
            loading = false,
            modules = course.modules.map { module ->
                ModuleItem(
                    id = module.id,
                    title = module.title,
                    description = module.description,
                    lessons = module.lessonIds.mapIndexed { index, id ->
                        val title = titles[id]
                        LessonItem(
                            id = id,
                            title = title ?: "Урок ${index + 1}",
                            status = when {
                                title == null -> LessonStatus.ComingSoon
                                id in prog.completedLessonIds -> LessonStatus.Done
                                else -> LessonStatus.Available
                            },
                        )
                    },
                )
            },
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), HomeState())
}
