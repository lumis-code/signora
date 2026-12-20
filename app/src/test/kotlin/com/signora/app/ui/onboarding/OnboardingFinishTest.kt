package com.signora.app.ui.onboarding

import com.signora.app.data.auth.AuthRepository
import com.signora.app.data.auth.SessionState
import com.signora.app.data.auth.User
import com.signora.app.data.content.ContentRepository
import com.signora.app.data.profile.ProfileRepository
import com.signora.app.domain.model.Course
import com.signora.app.domain.model.Lesson
import com.signora.app.domain.profile.UserProfile
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/** Двойное нажатие «Начать» в конце онбординга: профиль сохраняется и экран закрывается один раз. */
@OptIn(ExperimentalCoroutinesApi::class)
class OnboardingFinishTest {
    private class Profiles : ProfileRepository {
        val state = MutableStateFlow(UserProfile())
        var updates = 0
        override val profile: Flow<UserProfile> = state
        override suspend fun update(change: (UserProfile) -> UserProfile) {
            updates++
            state.value = change(state.value)
        }
    }

    private class Auth : AuthRepository {
        var guests = 0
        override val session: Flow<SessionState> = emptyFlow()
        override suspend fun finishOnboarding() = Unit
        override suspend fun signIn(email: String, password: String) = Result.success(User("", email))
        override suspend fun signUp(name: String, email: String, password: String) = Result.success(User(name, email))
        override suspend fun continueAsGuest() { guests++ }
        override suspend fun signOut() = Unit
    }

    private class Content : ContentRepository {
        override suspend fun course(language: String): Course? = null
        override suspend fun availableLessonIds(language: String) = emptySet<String>()
        override suspend fun lesson(id: String): Lesson? = null
    }

    private val dispatcher = StandardTestDispatcher()
    private val profiles = Profiles()
    private val auth = Auth()

    @Before
    fun setUp() = Dispatchers.setMain(dispatcher)

    @After
    fun tearDown() = Dispatchers.resetMain()

    private fun viewModel() = OnboardingViewModel(profiles, Content(), auth, reminders = null)

    @Test
    fun doubleTapSavesAndLeavesOnce() {
        val vm = viewModel()
        var done = 0
        vm.finish(asGuest = true) { done++ }
        vm.finish(asGuest = true) { done++ }
        dispatcher.scheduler.advanceUntilIdle()

        assertEquals("экран закрыт один раз", 1, done)
        assertEquals("профиль сохранён один раз", 1, profiles.updates)
        assertEquals("гость создан один раз", 1, auth.guests)
        assertTrue(profiles.state.value.onboardingCompleted)
    }
}
