package com.signora.app.ui.home

import com.signora.app.data.content.ContentParser
import com.signora.app.domain.profile.UserProfile
import com.signora.app.domain.progress.ProgressSummary
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class OverviewTest {
    private val course = ContentParser.parseCourse(File("src/main/assets/mock/course-rsl.json").readText())
    private val available = (File("src/main/assets/mock/lessons").listFiles().orEmpty().map { it.nameWithoutExtension } +
        "alphabet-01").toSet()

    @Test
    fun `статусы уровней следующий и в разработке`() {
        val o = HomeViewModel.overview(UserProfile(), course, available, ProgressSummary(todayMinutes = 5))
        val alphabet = o.modules.first().lessons
        assertEquals(LessonStatus.Next, alphabet[0].status)
        assertTrue(alphabet.drop(1).all { it.status == LessonStatus.ComingSoon })
        assertEquals("alphabet-01", o.nextLesson?.id)
        assertTrue(o.modules.drop(1).all { it.stub })
        assertEquals(0.5f, o.dailyProgress)
    }

    @Test
    fun `пройденная буква А отмечена`() {
        val o = HomeViewModel.overview(UserProfile(), course, available, ProgressSummary(completedLessonIds = setOf("alphabet-01")))
        assertEquals(LessonStatus.Done, o.modules.first().lessons[0].status)
        assertEquals(null, o.nextLesson)
    }

    @Test
    fun `всё пройдено - следующего урока нет`() {
        val o = HomeViewModel.overview(UserProfile(), course, available, ProgressSummary(completedLessonIds = available))
        assertEquals(null, o.nextLesson)
        assertEquals(1, o.modules.first().doneCount)
    }
}
