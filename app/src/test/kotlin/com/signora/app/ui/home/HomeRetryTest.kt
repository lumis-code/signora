package com.signora.app.ui.home

import com.signora.app.data.content.ContentParser
import com.signora.app.data.content.ContentRepository
import com.signora.app.data.profile.ProfileRepository
import com.signora.app.data.progress.AttemptLog
import com.signora.app.domain.catalog.CourseCatalog
import com.signora.app.domain.model.Course
import com.signora.app.domain.model.Lesson
import com.signora.app.domain.model.SignLanguage
import com.signora.app.domain.progress.Attempt
import com.signora.app.domain.progress.LessonRun
import com.signora.app.domain.progress.ProgressSummary
import com.signora.app.domain.profile.UserProfile
import com.signora.app.domain.session.ReplayXp
import com.signora.app.ui.designsystem.UiState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.io.File

/** Ошибка загрузки главной не должна «ломать» поток навсегда: «Повторить» снова загружает данные. */
@OptIn(ExperimentalCoroutinesApi::class)
class HomeRetryTest {
    private val course = ContentParser.parseCourse(File("src/main/assets/mock/course-rsl.json").readText())

    private class Profiles : ProfileRepository {
        override val profile: Flow<UserProfile> = MutableStateFlow(UserProfile())
        override suspend fun update(change: (UserProfile) -> UserProfile) = Unit
    }

    private class Content : ContentRepository {
        override suspend fun course(language: String): Course? = null
        override suspend fun availableLessonIds(language: String) = setOf("alphabet-01")
        override suspend fun lesson(id: String): Lesson? = null
    }

    /** Первые [failures] запросов курса падают (например, файл не прочитался). */
    private inner class Catalog(var failures: Int) : CourseCatalog {
        var calls = 0
        override suspend fun signLanguages(): List<SignLanguage> = emptyList()
        override suspend fun courseFor(signLanguageId: String): Course? {
            calls++
            if (failures > 0) { failures--; error("не прочитать курс") }
            return course
        }
    }

    private class Log : AttemptLog {
        override suspend fun record(attempt: Attempt) = Unit
        override suspend fun finishLesson(run: LessonRun) = ReplayXp.Award(run.xp, ReplayXp.Kind.First)
        override fun summary(language: String): Flow<ProgressSummary> = flowOf(ProgressSummary())
    }

    private val dispatcher = UnconfinedTestDispatcher()
    private val collector = CoroutineScope(dispatcher)

    @Before
    fun setUp() = Dispatchers.setMain(dispatcher)

    @After
    fun tearDown() {
        collector.cancel()
        Dispatchers.resetMain()
    }

    private fun viewModel(catalog: CourseCatalog) =
        HomeViewModel(Profiles(), Content(), Log(), catalog, computeDispatcher = dispatcher)
            .also { vm -> collector.launch { vm.state.collect {} } }

    @Test
    fun retryAfterErrorLoadsAgain() {
        val catalog = Catalog(failures = 1)
        val vm = viewModel(catalog)
        assertTrue("сначала ошибка", vm.state.value is UiState.Error)

        vm.retry()
        val ready = vm.state.value
        assertTrue("после «Повторить» данные загружены", ready is UiState.Ready)
        assertEquals(2, catalog.calls)
    }

    @Test
    fun repeatedErrorsKeepRetryWorking() {
        val catalog = Catalog(failures = 2)
        val vm = viewModel(catalog)
        vm.retry()
        assertTrue("вторая ошибка тоже показана", vm.state.value is UiState.Error)
        vm.retry()
        assertTrue(vm.state.value is UiState.Ready)
        assertEquals(3, catalog.calls)
    }
}
