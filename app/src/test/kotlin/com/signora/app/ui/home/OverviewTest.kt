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
    fun `статусы уроков пройден следующий доступен скоро`() {
        val o = HomeViewModel.overview(
            UserProfile(), course, available,
            ProgressSummary(totalXp = 30, completedLessonIds = setOf("alphabet-01"), todayMinutes = 5),
        )
        val alphabet = o.modules.first().lessons
        assertEquals(LessonStatus.Done, alphabet[0].status)
        assertEquals(LessonStatus.Next, alphabet[1].status)
        assertEquals(LessonStatus.Available, alphabet[2].status)
        assertEquals("alphabet-02", o.nextLesson?.id)
        assertTrue(o.modules.drop(1).all { m -> m.lessons.all { it.status == LessonStatus.ComingSoon } })
        assertEquals(0.5f, o.dailyProgress)
    }

    @Test
    fun `всё пройдено - следующего урока нет`() {
        val o = HomeViewModel.overview(UserProfile(), course, available, ProgressSummary(completedLessonIds = available))
        assertEquals(null, o.nextLesson)
        assertEquals(1f, o.modules.first().progress)
    }
}
