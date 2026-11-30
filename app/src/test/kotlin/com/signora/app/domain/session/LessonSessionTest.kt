package com.signora.app.domain.session

import com.signora.app.domain.check.CheckResult
import com.signora.app.domain.model.ConversationTurn
import com.signora.app.domain.model.Exercise
import com.signora.app.domain.model.Lesson
import com.signora.app.domain.progress.Attempt
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LessonSessionTest {
    private val watch = Exercise.WatchLearn("letter_b", "placeholder", "Б", null)
    private val recognize = Exercise.Recognize("letter_b", "placeholder", listOf("Б", "В"), "Б", "Это Б")
    private val practice = Exercise.Practice("letter_b", "placeholder", null, null)
    private val dialog = Exercise.Conversation(
        "Имя",
        listOf(
            ConversationTurn.Partner(listOf("letter_a"), "placeholder", "..."),
            ConversationTurn.LearnerChoice("Кто?", listOf("АНЯ", "ЯНА"), "АНЯ"),
        ),
        null,
    )
    private fun lesson(vararg ex: Exercise) = Lesson("t", "Тест", "rsl", ex.toList(), mock = true)

    @Test
    fun `урок без ошибок даёт XP и бонусы`() {
        val attempts = mutableListOf<Attempt>()
        var now = 0L
        val s = LessonSession(lesson(watch, recognize), clock = { now }, onAttempt = { attempts += it })
        s.answer(Answer.Acknowledge); s.next()
        s.answer(Answer.Option("Б")); s.next()
        now = 120_000
        assertTrue(s.isFinished)
        val r = s.result()
        assertEquals(2 + 10 + XpRules.LESSON_BONUS + XpRules.PERFECT_BONUS, r.xp)
        assertEquals(1f, r.accuracy)
        assertTrue(r.mistakes.isEmpty())
        assertEquals(listOf("letter_b"), r.newSignIds)
        assertEquals(2, attempts.size)
        assertEquals(120_000, r.finishedAtMs - r.startedAtMs)
    }

    @Test
    fun `ошибка возвращается позже и даёт половину XP со второй попытки`() {
        val s = LessonSession(lesson(recognize, watch))
        val wrong = s.answer(Answer.Option("В"))
        assertFalse(wrong.correct)
        assertEquals("Б", wrong.correctAnswer)
        s.next()
        assertTrue(s.current is Exercise.WatchLearn)
        s.answer(Answer.Acknowledge); s.next()
        assertTrue(s.isRetryRound)
        assertEquals(2, s.currentAttempt)
        s.answer(Answer.Option("Б")); s.next()
        assertTrue(s.isFinished)
        val r = s.result()
        assertEquals(2 + 5 + XpRules.LESSON_BONUS, r.xp)
        assertEquals(0f, r.accuracy)
        assertEquals(1f, r.finalAccuracy)
        assertEquals(1, r.mistakesCorrected)
        assertEquals(listOf("recognize"), r.mistakes.map { it.type })
    }

    @Test
    fun `повторный ответ до перехода ничего не меняет`() {
        val s = LessonSession(lesson(recognize))
        s.answer(Answer.Option("В"))
        val again = s.answer(Answer.Option("Б"))
        assertFalse(again.correct)
    }

    @Test
    fun `пропуск практики не ошибка и не повторяется`() {
        val s = LessonSession(lesson(practice))
        val g = s.answer(Answer.Skip)
        assertTrue(g.skipped)
        s.next()
        assertTrue(s.isFinished)
        assertTrue(s.result().mistakes.isEmpty())
    }

    @Test
    fun `практика засчитывается по результату камеры`() {
        val s = LessonSession(lesson(practice))
        val g = s.answer(Answer.Camera(CheckResult(recognized = true, confidence = 0.8f)))
        assertTrue(g.correct)
        assertEquals(0.8f, g.score)
        s.next()
        assertEquals(15 + XpRules.LESSON_BONUS + XpRules.PERFECT_BONUS, s.result().xp)
    }

    @Test
    fun `тренировка без ИИ не считается проверенным ответом`() {
        val s = LessonSession(lesson(recognize, practice))
        s.answer(Answer.Option("Б")); s.next()
        val g = s.answer(Answer.Practiced)
        assertTrue(g.unchecked)
        assertTrue(g.correct)
        s.next()
        assertTrue(s.isFinished)
        val r = s.result()
        assertEquals(1, r.graded)
        assertEquals(1f, r.accuracy)
        assertEquals(10 + XpRules.PRACTICE_UNCHECKED + XpRules.LESSON_BONUS + XpRules.PERFECT_BONUS, r.xp)
    }

    @Test
    fun `заглушка распознавания не считается ИИ-проверкой`() {
        val check = com.signora.app.recognition.SignCheck(com.signora.recognition.FakeSignRecognizer())
        assertFalse(check.aiConnected)
    }

    @Test
    fun `диалог с исправленной ошибкой засчитан и не повторяется`() {
        val s = LessonSession(lesson(dialog))
        val g = s.answer(Answer.Dialog(mistakes = 1))
        assertTrue(g.correct)
        assertEquals(1, g.fixedMistakes)
        s.next()
        assertTrue(s.isFinished)
        val r = s.result()
        assertEquals(0f, r.accuracy)
        assertEquals(listOf<Exercise>(dialog), r.mistakes)
        assertEquals(5 + XpRules.LESSON_BONUS, r.xp)
    }

    @Test
    fun `диалог без ошибок даёт полный XP`() {
        val s = LessonSession(lesson(dialog))
        s.answer(Answer.Dialog(mistakes = 0)); s.next()
        assertEquals(10 + XpRules.LESSON_BONUS + XpRules.PERFECT_BONUS, s.result().xp)
    }

    @Test
    fun `урок повторения ошибок собирается из ошибок`() {
        val base = lesson(recognize, watch)
        val s = LessonSession(base)
        s.answer(Answer.Option("В")); s.next()
        s.answer(Answer.Acknowledge); s.next()
        s.answer(Answer.Option("Б")); s.next()
        val review = s.result().mistakesLesson(base)!!
        assertEquals("t~review", review.id)
        assertEquals(listOf(listOf("letter_b")), review.exercises.map { it.signIds })
        assertNull(LessonSession(lesson(watch)).also { it.answer(Answer.Acknowledge); it.next() }.result().mistakesLesson(base))
    }
}
