package com.signora.app.domain.plan

import com.signora.app.data.content.ContentParser
import com.signora.app.domain.profile.UserProfile
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** ТЗ «Глава 2», разделы 1 и 7: когда открывается глава 2 и как туда зовут. */
class ChapterGateTest {
    private val course = ContentParser.parseCourse(File("src/main/assets/mock/course-rsl.json").readText())
    private val words = course.modules.single { it.id == ChapterGate.WORDS_MODULE }.lessons.map { it.id }
    private val alphabet = course.modules.single { it.id == ChapterGate.ALPHABET_MODULE }.lessons.map { it.id }
    private val all = (alphabet + words).toSet()

    @Test
    fun `до «А, Б, В» глава 2 закрыта целиком, алфавит открыт`() {
        assertEquals(words.toSet(), ChapterGate.locked(course, emptySet()))
        assertTrue(alphabet.none { it in ChapterGate.locked(course, emptySet()) })
    }

    @Test
    fun `после «А, Б, В» открыт первый уровень слов, дальше - по очереди`() {
        assertEquals(words.drop(1).toSet(), ChapterGate.locked(course, setOf("alphabet-01")))
        assertEquals(words.drop(2).toSet(), ChapterGate.locked(course, setOf("alphabet-01", "words-01")))
        assertTrue(ChapterGate.locked(course, setOf("alphabet-01") + words.dropLast(1)).isEmpty())
    }

    @Test
    fun `глава 2 только что открылась - пока не пройден первый уровень слов`() {
        assertFalse(ChapterGate.justUnlocked(emptySet()))
        assertTrue(ChapterGate.justUnlocked(setOf("alphabet-01")))
        assertFalse(ChapterGate.justUnlocked(setOf("alphabet-01", "words-01")))
    }

    @Test
    fun `x2 XP - только за первый уровень слов`() {
        assertEquals(2, ChapterGate.xpMultiplier("words-01"))
        assertEquals(1, ChapterGate.xpMultiplier("words-02"))
        assertEquals(1, ChapterGate.xpMultiplier("alphabet-01"))
    }

    @Test
    fun `«Продолжить» чередует главы - сначала слова после «А, Б, В», потом снова буквы`() {
        fun next(completed: Set<String>) = PlanGenerator.build(UserProfile(), course, all, completed).nextLessonId
        assertEquals("alphabet-01", next(emptySet()))
        assertEquals("words-01", next(setOf("alphabet-01")))
        assertEquals(alphabet[1], next(setOf("alphabet-01", "words-01")))
        assertEquals("words-02", next(setOf("alphabet-01", "words-01", alphabet[1])))
    }

    @Test
    fun `закрытые уровни не попадают в «Продолжить»`() {
        // Даже если алфавит весь пройден, глава 2 идёт по очереди.
        val done = alphabet.toSet() + "words-01"
        assertEquals("words-02", PlanGenerator.build(UserProfile(), course, all, done).nextLessonId)
    }
}
