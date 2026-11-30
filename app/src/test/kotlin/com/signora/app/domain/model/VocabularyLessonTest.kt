package com.signora.app.domain.model

import com.signora.app.data.content.ContentParser
import com.signora.app.data.content.VocabularyParser
import com.signora.app.domain.check.CheckResult
import com.signora.app.domain.session.Answer
import com.signora.app.domain.session.Grader
import com.signora.app.domain.session.LessonSession
import com.signora.app.domain.session.XpRules
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * Глава 2 «Первые слова»: только изучение жестов и практика у камеры.
 * Вопросов с вариантами ответа и заданий на выбор русского слова нет.
 */
class VocabularyLessonTest {
    private val chapter = VocabularyParser.parse(File("../content/vocabulary/first-words.json").readText())
    private val lessons = chapter.levels.map { VocabularyLessonBuilder.build(chapter, it.id)!! }

    @Test
    fun `пять уровней, 13 слов, id уникальны, уровни ссылаются на существующие слова`() {
        assertEquals(listOf("words-01", "words-02", "words-03", "words-04", "words-05"), chapter.levels.map { it.id })
        assertEquals(13, chapter.words.size)
        assertEquals(13, chapter.words.map { it.id }.toSet().size)
        chapter.levels.flatMap { it.wordIds }.forEach { assertNotNull(it, chapter.word(it)) }
        assertEquals(listOf(4, 3, 3, 3, 0), chapter.levels.map { it.wordIds.size })
        assertTrue(chapter.levels.last().review)
    }

    @Test
    fun `черновик - жесты не проверены, видео и распознавания нет, ничего не выдумано`() {
        chapter.words.forEach { w ->
            assertEquals(w.id, ContentStatus.DRAFT, w.status)
            assertFalse(w.id, w.gestureValidated)
            assertFalse(w.id, w.hasVideo)
            assertEquals(w.id, null, w.gesture.explanation)
            assertEquals(w.id, null, w.recognition.classId)
        }
    }

    @Test
    fun `в главе нет вопросов с вариантами, ситуаций и пар`() {
        val types = lessons.flatMap { it.exercises }.map { it::class }.toSet()
        assertEquals(setOf(Exercise.WordIntro::class, Exercise.Practice::class), types)
    }

    @Test
    fun `каждое новое слово - карточка, затем сразу практика жеста`() {
        val l = lessons[0]
        val pairs = l.exercises.zip(l.stages).filter { it.second != LessonStage.WORDS_REVIEW }
        assertEquals(8, pairs.size)
        pairs.chunked(2).zip(listOf("Я", "Ты", "Он", "Она")).forEach { (two, word) ->
            val intro = two[0].first as Exercise.WordIntro
            val practice = two[1].first as Exercise.Practice
            assertEquals(word, intro.card.word)
            assertEquals(word, practice.target)
            assertEquals(LessonStage.WORDS_LEARN, two[0].second)
            assertEquals(LessonStage.WORDS_PRACTICE, two[1].second)
        }
        // Карточка: видео ещё нет, объяснения жеста нет — ничего не подставлено.
        l.exercises.filterIsInstance<Exercise.WordIntro>().forEach {
            assertEquals(null, it.card.video)
            assertEquals(null, it.card.gestureExplanation)
        }
    }

    @Test
    fun `камера без самозачёта, пропуск - не ошибка и 0 XP`() {
        lessons.flatMap { it.exercises }.filterIsInstance<Exercise.Practice>().forEach { p ->
            assertFalse(p.selfPractice)
            assertTrue(p.word)
            val g = Grader.grade(p, Answer.Skip)
            assertTrue(g.skipped)
            assertFalse(g.correct)
            assertEquals(0, XpRules.forAnswer(p, g, 1))
        }
    }

    @Test
    fun `в конце уровня - повторение жестов прошлых уровней, уровень 5 - все жесты`() {
        fun reviewed(i: Int) = lessons[i].exercises.zip(lessons[i].stages)
            .filter { it.second == LessonStage.WORDS_REVIEW }.map { (it.first as Exercise.Practice).itemId }
        assertTrue(reviewed(0).isEmpty())
        val pronouns = chapter.levels[0].wordIds.toSet()
        assertTrue(reviewed(1).isNotEmpty() && reviewed(1).all { it in pronouns })
        assertTrue(reviewed(3).size <= VocabularyLessonBuilder.MAX_REVIEW)
        // Повторение берёт жесты из разных прошлых уровней.
        assertTrue(reviewed(3).map { chapter.word(it!!)!!.category }.toSet().size >= 2)
        assertEquals(chapter.words.map { it.id }.toSet(), reviewed(4).toSet())
        assertTrue(lessons[4].exercises.none { it is Exercise.WordIntro })
    }

    @Test
    fun `без распознавателя урок проходится, ничего не засчитано, итог без проверенных ответов`() {
        val s = LessonSession(lessons[0], 1)
        while (!s.isFinished) {
            if (s.current is Exercise.Practice) s.answer(Answer.Skip) else s.answer(Answer.Acknowledge)
            s.next()
        }
        val r = s.result()
        assertEquals(0, r.graded)
        assertTrue(r.aiVerifiedSignIds.isEmpty() && r.practisedSignIds.isEmpty())
        assertTrue(r.words.isEmpty())
        assertEquals(s.total, s.done)
        // За урок — только обычный бонус за прохождение, за жесты — 0.
        assertEquals(4 * 2 + XpRules.LESSON_BONUS + XpRules.PERFECT_BONUS, r.xp)
    }

    @Test
    fun `когда распознаватель подключат - неудача возвращается позже и считается честно`() {
        val s = LessonSession(lessons[0], 3)
        var failed = false
        while (!s.isFinished) {
            when (val e = s.current) {
                is Exercise.Practice -> {
                    val ok = !(e.target == "Он" && !failed)
                    if (!ok) failed = true
                    s.answer(Answer.Camera(CheckResult(ok, if (ok) 0.9f else 0.1f)))
                }
                else -> s.answer(Answer.Acknowledge)
            }
            s.next()
        }
        val r = s.result()
        assertEquals(1, r.mistakesCorrected)
        assertEquals(r.graded - 1, r.correctFirstTry)
        assertTrue(r.words.single { it.id == "pron_on" }.needsPractice)
    }

    @Test
    fun `журнал - пропуск камеры не записывается`() {
        val attempts = mutableListOf<String>()
        val s = LessonSession(lessons[0], 2, onAttempt = { attempts += it.exerciseType })
        while (!s.isFinished) {
            if (s.current is Exercise.Practice) s.answer(Answer.Skip) else s.answer(Answer.Acknowledge)
            s.next()
        }
        assertTrue(attempts.isEmpty())
    }

    @Test
    fun `видео появится - карточка и камера покажут его без правок кода`() {
        val withVideo = chapter.copy(words = chapter.words.map { w ->
            if (w.id == "pron_ya") w.copy(media = VocabularyWord.Media(video = "pron_ya.mp4")) else w
        })
        val l = VocabularyLessonBuilder.build(withVideo, "words-01")!!
        assertEquals("pron_ya.mp4", l.exercises.filterIsInstance<Exercise.WordIntro>().first { it.card.id == "pron_ya" }.card.video)
        assertEquals("pron_ya.mp4", l.exercises.filterIsInstance<Exercise.Practice>().first { it.target == "Я" }.video)
        // Вопросов с вариантами не появляется и с видео.
        assertTrue(l.exercises.none { it is Exercise.Recognize || it is Exercise.ChooseSign })
    }

    @Test
    fun `парсер читает объяснение жеста, источник и материалы`() {
        val json = """{"id":"x","levels":[],"words":[{"id":"w","word":"Да","translation":"yes","meaning":"…","source":"словарь",
            "gesture":{"signId":"word_da","explanation":"описание","validated":true,"validatedBy":"Н."},
            "media":{"video":"da.mp4","poster":"da.jpg","source":"запись 2027"},
            "materials":[{"type":"link","title":"Статья","ref":"https://example.org"}]}]}"""
        val w = VocabularyParser.parse(json).words.single()
        assertEquals("описание", w.gesture.explanation)
        assertEquals("word_da", w.gestureId)
        assertTrue(w.gestureValidated && w.hasVideo)
        assertEquals("запись 2027", w.media.source)
        assertEquals("Статья", w.materials.single().title)
    }

    @Test
    fun `проверенным жест считается только с отметкой носителя`() {
        val w = chapter.words.first()
        assertFalse(w.copy(gesture = VocabularyWord.Gesture(validated = true)).gestureValidated)
        assertTrue(w.copy(gesture = VocabularyWord.Gesture(validated = true, validatedBy = "носитель")).gestureValidated)
    }

    @Test
    fun `глава 2 в курсе - пять уровней с теми же id`() {
        val course = ContentParser.parseCourse(File("src/main/assets/mock/course-rsl.json").readText())
        val m = course.modules[1]
        assertEquals("first-words", m.id)
        assertFalse(m.stub)
        assertEquals(chapter.levels.map { it.id }, m.lessons.map { it.id })
        assertTrue(course.modules.drop(2).all { it.stub && it.lessons.isEmpty() })
    }
}
