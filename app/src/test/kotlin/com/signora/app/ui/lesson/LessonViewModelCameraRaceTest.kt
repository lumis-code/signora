package com.signora.app.ui.lesson

import com.signora.app.data.content.ContentRepository
import com.signora.app.data.progress.AttemptLog
import com.signora.app.domain.model.Course
import com.signora.app.domain.model.Exercise
import com.signora.app.domain.model.Lesson
import com.signora.app.domain.progress.Attempt
import com.signora.app.domain.progress.LessonRun
import com.signora.app.domain.progress.ProgressSummary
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
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/**
 * Итог камеры приходит из потока камеры и применяется в главном потоке чуть позже.
 * Если ученик за это время пропустил задание и перешёл дальше, итог не должен засчитаться новому заданию.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class LessonViewModelCameraRaceTest {
    private class Recognizer(var answer: SignResult? = null) : SignRecognizer {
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
        override suspend fun record(attempt: Attempt) { attempts += attempt }
        override suspend fun finishLesson(run: LessonRun) = ReplayXp.Award(run.xp, ReplayXp.Kind.First)
        override fun summary(language: String): Flow<ProgressSummary> = emptyFlow()
    }

    private val lesson = Lesson(
        "t", "Тест", "rsl",
        listOf(Exercise.Practice("letter_a", "placeholder", null, null), Exercise.Practice("letter_b", "placeholder", null, null)),
        mock = true,
    )
    private val dispatcher = StandardTestDispatcher()
    private val bitmap = emptyTestBitmap()
    private val recognizer = Recognizer()
    private val log = Log()

    @Before
    fun setUp() = Dispatchers.setMain(dispatcher)

    @After
    fun tearDown() = Dispatchers.resetMain()

    private fun viewModel() = LessonViewModel("t", Content(lesson), log, SignCheck(recognizer), fixedSeed = 1L)
        .also { dispatcher.scheduler.advanceUntilIdle() }

    private val LessonViewModel.playing get() = ui.value as LessonUi.Playing

    @Test
    fun resultAfterSkipAndNextIsNotCountedForNextExercise() {
        val vm = viewModel()
        val first = vm.playing.exercise
        vm.startCheck()
        recognizer.answer = SignResult(0.9f, passed = true)
        // Поток камеры получил итог, но главный поток его ещё не применил…
        vm.onFrame(bitmap, 0)
        // …а ученик уже пропустил задание и перешёл к следующему.
        vm.skipCheck()
        vm.next()
        dispatcher.scheduler.advanceUntilIdle()

        val now = vm.playing
        assertTrue("открыто следующее задание", now.exercise != first)
        assertNull("новое задание ждёт ответ, итог прошлого не засчитан", now.grade)
        assertTrue("попытка не записана ни прошлому, ни новому заданию", log.attempts.isEmpty())
    }

    @Test
    fun resultAfterSkipOnSameExerciseIsIgnored() {
        val vm = viewModel()
        vm.startCheck()
        recognizer.answer = SignResult(0.9f, passed = true)
        vm.onFrame(bitmap, 0)
        vm.skipCheck()
        dispatcher.scheduler.advanceUntilIdle()

        assertEquals("остался ответ «пропуск»", true, vm.playing.grade?.skipped)
        assertTrue(log.attempts.isEmpty())
    }

    @Test
    fun resultWithoutSkipIsCounted() {
        val vm = viewModel()
        vm.startCheck()
        recognizer.answer = SignResult(0.9f, passed = true)
        vm.onFrame(bitmap, 0)
        dispatcher.scheduler.advanceUntilIdle()

        assertEquals(true, vm.playing.grade?.aiChecked)
        assertEquals(listOf("letter_a"), log.attempts.map { it.signId })
    }
}
