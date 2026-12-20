package com.signora.app.ui.lesson

import com.signora.app.ui.designsystem.MascotPose
import org.junit.Assert.assertEquals
import org.junit.Test

/** Барс на итоге урока (решение 2026-12-20): радуется при любом исходе, MindBlown не показываем. */
class ResultMascotPoseTest {
    @Test
    fun perfectLessonShowsCheer() {
        assertEquals("урок без ошибок", MascotPose.Cheer, resultMascotPose(graded = 6, mistakes = 0))
        assertEquals("один проверенный ответ, верный", MascotPose.Cheer, resultMascotPose(graded = 1, mistakes = 0))
    }

    @Test
    fun lessonWithMistakesShowsCheer() {
        assertEquals("одна ошибка", MascotPose.Cheer, resultMascotPose(graded = 6, mistakes = 1))
        assertEquals("все ответы с ошибкой", MascotPose.Cheer, resultMascotPose(graded = 6, mistakes = 6))
    }

    @Test
    fun trainingOnlyLessonShowsCheer() {
        assertEquals(MascotPose.Cheer, resultMascotPose(graded = 0, mistakes = 0))
    }
}
