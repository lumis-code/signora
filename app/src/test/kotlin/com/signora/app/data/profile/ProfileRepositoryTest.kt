package com.signora.app.data.profile

import androidx.datastore.preferences.core.mutablePreferencesOf
import androidx.datastore.preferences.core.stringPreferencesKey
import com.signora.app.domain.profile.DailyGoal
import com.signora.app.domain.profile.LearningGoal
import com.signora.app.testing.FakePreferencesStore
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ProfileRepositoryTest {
    private val key = stringPreferencesKey("profile_json")
    private val brokenKey = stringPreferencesKey("profile_json_broken")
    private val errors = mutableListOf<String>()

    private fun repo(store: FakePreferencesStore) = DataStoreProfileRepository(store) { message, _ -> errors += message }

    @Test
    fun parallelUpdatesDoNotLoseEachOther() = runTest {
        val store = FakePreferencesStore()
        val r = repo(store)
        listOf(
            async { r.update { it.copy(goal = LearningGoal.WORK) } },
            async { r.update { it.copy(dailyGoal = DailyGoal.INTENSE) } },
            async { r.update { it.copy(onboardingCompleted = true) } },
        ).awaitAll()

        val p = r.profile.first()
        assertEquals(LearningGoal.WORK, p.goal)
        assertEquals(DailyGoal.INTENSE, p.dailyGoal)
        assertTrue(p.onboardingCompleted)
    }

    @Test
    fun unknownEnumValueFallsBackToDefaultInsteadOfLosingProfile() = runTest {
        val json = """{"languageCode":"rsl","dailyGoal":"EXTREME","onboardingCompleted":true}"""
        val r = repo(FakePreferencesStore(mutablePreferencesOf(key to json)))

        val p = r.profile.first()
        assertEquals("значение из новой версии → по умолчанию", DailyGoal.REGULAR, p.dailyGoal)
        assertTrue("остальной профиль сохранён", p.onboardingCompleted)
        assertTrue(errors.isEmpty())
    }

    @Test
    fun brokenJsonIsKeptAndLoggedOnUpdate() = runTest {
        val broken = """{"languageCode":"rsl","onboardingCompleted":"""
        val store = FakePreferencesStore(mutablePreferencesOf(key to broken))
        val r = repo(store)

        r.update { it.copy(goal = LearningGoal.PERSONAL) }

        assertEquals("испорченный текст не стёрт молча", broken, store.current[brokenKey])
        assertEquals(LearningGoal.PERSONAL, r.profile.first().goal)
        assertTrue("сбой записан в лог", errors.isNotEmpty())

        r.update { it.copy(goal = LearningGoal.WORK) }
        assertEquals("копия первой испорченной версии не перезаписывается", broken, store.current[brokenKey])
    }
}
