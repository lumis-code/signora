package com.signora.app.ui.lesson

import com.signora.app.data.content.ContentRepository
import com.signora.app.data.progress.AttemptLog
import com.signora.app.domain.model.Course
import com.signora.app.domain.model.Exercise
import com.signora.app.domain.model.Lesson
import com.signora.app.domain.progress.Attempt
import com.signora.app.domain.progress.LessonRun
import com.signora.app.domain.progress.ProgressSummary
import com.signora.app.domain.session.LessonSession
import com.signora.app.domain.session.ReplayXp
import com.signora.app.recognition.SignCheck
import com.signora.app.recognition.emptyTestBitmap
import com.signora.recognition.FrameInput
import com.signora.recognition.SignRecognizer
import com.signora.recognition.SignResult
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/**
 * Модель распознавания не загрузилась (решение 2026-12-20): задание становится тренировкой без ИИ
 * до конца урока, попытка у камеры не записывается, жест не попадает в «проверено ИИ».
 */
@OptIn(ExperimentalCoroutinesApi::class)
class LessonViewModelAiUnavailableTest {
    private class Recognizer(var unavailable: Boolean = false, var answer: SignResult? = null) : SignRecognizer {
        override fun start(targetSignId: String) = Unit
        override fun submit(frame: FrameInput) = Unit
        override fun result(): SignResult? = answer
        override fun stop() = Unit
    }

    private class Content(private val lesson: Lesson) : ContentRepository {
        override suspend fun course(language: String): Course? = null
        override suspend fun availableLessonIds(language: String) = setOf(lesson.id)
        override suspend fun lesson(id: String) = lesson.takeIf { it.id == id }
        override suspend fun recognizableSignIds() = setOf("letter_a", "letter_b")
    }

    private class Log : AttemptLog {
        val attempts = mutableListOf<Attempt>()
        val runs = mutableListOf<LessonRun>()
        override suspend fun record(attempt: Attempt) { attempts += attempt }
        override suspend fun finishLesson(run: LessonRun): ReplayXp.Award { runs += run; return ReplayXp.Award(run.xp, ReplayXp.Kind.First) }
        override fun summary(language: String): Flow<ProgressSummary> = emptyFlow()
    }

    private val lesson = Lesson(
        "t", "Тест", "rsl",
        listOf(Exercise.Practice("letter_a", "placeholder", null, null), Exercise.Practice("letter_b", "placeholder", null, null)),
        mock = true,
    )
    private val bitmap = emptyTestBitmap()
    private val recognizer = Recognizer()
    private val log = Log()

    @Before
    fun setUp() = Dispatchers.setMain(UnconfinedTestDispatcher())

    @After
    fun tearDown() = Dispatchers.resetMain()

    private fun viewModel() = LessonViewModel(
        "t", Content(lesson), log,
        SignCheck(recognizer, modelUnavailable = { (it as Recognizer).unavailable }),
        fixedSeed = 1L,
    )

    private val LessonViewModel.playing get() = ui.value as LessonUi.Playing

    @Test
    fun unavailableModelTurnsLessonIntoPracticeWithoutAttemptOrAiVerified() {
        val vm = viewModel()
        assertTrue("до сбоя проверка ИИ включена", vm.playing.aiCheck)

        recognizer.unavailable = true
        vm.startCheck()
        vm.onFrame(bitmap, 0)

        assertFalse("задание стало тренировкой", vm.playing.aiCheck)
        assertFalse("камера больше не ждёт жест", vm.playing.checking)
        assertNull("ответа нет: задание не засчитано и не провалено", vm.playing.grade)
        assertTrue("попытка у камеры не записана", log.attempts.isEmpty())

        vm.practiced()
        assertEquals(false, vm.playing.grade?.aiChecked)
        vm.next()
        assertFalse("и следующий жест урока без ИИ", vm.playing.aiCheck)
        vm.practiced()
        vm.next()

        val finished = vm.ui.value as LessonUi.Finished
        assertTrue("ничего не «проверено ИИ»", finished.result.aiVerifiedSignIds.isEmpty())
        assertEquals("записаны только тренировки", listOf(LessonSession.PRACTICE_SELF, LessonSession.PRACTICE_SELF), log.attempts.map { it.exerciseType })
    }

    @Test
    fun workingModelStillVerifiesGesture() {
        val vm = viewModel()
        recognizer.answer = SignResult(0.9f, passed = true)
        vm.startCheck()
        vm.onFrame(bitmap, 0)

        assertEquals(true, vm.playing.grade?.aiChecked)
        assertTrue(vm.playing.aiCheck)
        assertEquals(1, log.attempts.size)
    }
}
