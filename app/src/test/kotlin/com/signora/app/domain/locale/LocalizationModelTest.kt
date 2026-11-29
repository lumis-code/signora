package com.signora.app.domain.locale

import com.signora.app.data.content.ContentRepository
import com.signora.app.data.content.LocalCourseCatalog
import com.signora.app.domain.model.Course
import com.signora.app.domain.model.Lesson
import com.signora.app.domain.model.SignLanguage
import com.signora.app.domain.model.SignLanguages
import com.signora.app.domain.profile.UserProfile
import com.signora.app.domain.profile.signLanguageId
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AppLocaleTest {
    @Test
    fun `системный язык используется, если он поддерживается`() {
        assertEquals(AppLocale.RU, AppLocale.resolveFirstRun(listOf("ru-RU"), existingUser = false))
        assertEquals(AppLocale.EN, AppLocale.resolveFirstRun(listOf("en-GB"), existingUser = false))
    }

    @Test
    fun `берётся первый поддерживаемый из списка языков телефона`() {
        assertEquals(AppLocale.RU, AppLocale.resolveFirstRun(listOf("de-DE", "ru-KZ", "en-US"), existingUser = false))
    }

    @Test
    fun `неподдерживаемый язык - запасной`() {
        assertEquals(AppLocale.FALLBACK, AppLocale.resolveFirstRun(listOf("de-DE", "fr-FR"), existingUser = false))
        assertEquals(AppLocale.FALLBACK, AppLocale.resolveFirstRun(emptyList(), existingUser = false))
    }

    @Test
    fun `тем, кто учился до обновления, интерфейс остаётся русским`() {
        assertEquals(AppLocale.RU, AppLocale.resolveFirstRun(listOf("en-US"), existingUser = true))
    }

    @Test
    fun `показываются только готовые переводы`() {
        assertTrue(AppLocale.supported.all { it.ready })
        assertNull(AppLocale.byTag("kk"))
    }
}

class SignLanguageTest {
    @Test
    fun `РЖЯ доступен, ASL и BSL - скоро, у них нет курса`() {
        assertTrue(SignLanguages.RSL.available)
        assertFalse(SignLanguages.ASL.available)
        assertFalse(SignLanguages.BSL.available)
        assertEquals(listOf("rsl", "asl", "bsl"), SignLanguages.all.map { it.id })
        assertEquals(SignLanguage.Status.COMING_SOON, SignLanguages.ASL.status)
    }

    @Test
    fun `старый профиль читается как РЖЯ, а язык интерфейса не участвует`() {
        assertEquals("rsl", UserProfile().signLanguageId)
        // Идентификаторы жестовых языков не совпадают с кодами языков интерфейса.
        val localeTags = AppLocale.entries.map { it.tag }.toSet()
        assertTrue(SignLanguages.all.none { it.id in localeTags })
    }

    private val fakeContent = object : ContentRepository {
        override suspend fun course(language: String): Course? =
            if (language == "rsl") Course(id = "rsl", language = "rsl", title = "РЖЯ", modules = emptyList(), mock = true) else null
        override suspend fun availableLessonIds(language: String): Set<String> = emptySet()
        override suspend fun lesson(id: String): Lesson? = null
    }

    @Test
    fun `каталог отдаёт курс только доступного языка`() = runTest {
        val catalog = LocalCourseCatalog(fakeContent)
        assertNotNull(catalog.courseFor("rsl"))
        assertNull(catalog.courseFor("asl"))
        assertNull(catalog.courseFor("bsl"))
        assertNull(catalog.courseFor("unknown"))
        assertEquals(3, catalog.signLanguages().size)
    }
}
