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
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * Глава 2 «Первые слова» по ТЗ «Глава 2»: 5 уровней по 3 слова и уровень-повторение,
 * этапы «Знакомство → Различаем → Соединяем → Камера → Повторение прошлого»,
 * ошибки возвращаются позже и в другом виде.
 */
class VocabularyLessonTest {
    private val chapter = VocabularyParser.parse(File("../content/vocabulary/first-words.json").readText())
    private val lessons = chapter.levels.map { VocabularyLessonBuilder.build(chapter, it.id)!! }

    /** Слова уровней 0..[i] (то, что ученик уже видел к концу уровня i). */
    private fun seen(i: Int) = chapter.levels.take(i + 1).flatMap { it.wordIds }.mapNotNull(chapter::word)
    private fun seenWords(i: Int) = seen(i).map { it.word }.toSet()

    /** Верный ответ на задание; камера — пропуск (распознавателя для слов пока нет). */
    private fun right(e: Exercise): Answer = when (e) {
        is Exercise.Recognize -> Answer.Option(e.answer)
        is Exercise.ChooseSign -> Answer.Sign(e.answerSignId)
        is Exercise.MatchPairs -> Answer.Items(emptyList())
        is Exercise.QuickRound -> Answer.Items(emptyList())
        is Exercise.TrueFalse -> Answer.YesNo(e.isMatch)
        is Exercise.Practice -> Answer.Skip
        else -> Answer.Acknowledge
    }

    /** Пройти урок; [wrong] решает, ответить ли на текущее задание неверно (и как). */
    private fun play(s: LessonSession, wrong: (Exercise, Int) -> Answer? = { _, _ -> null }): List<Exercise> {
        val shown = mutableListOf<Exercise>()
        while (!s.isFinished) {
            val e = s.current!!
            shown += e
            s.answer(wrong(e, s.currentAttempt) ?: right(e))
            s.next()
        }
        return shown
    }

    @Test
    fun `6 уровней, 15 слов, id уникальны, уровни ссылаются на существующие слова`() {
        assertEquals((1..6).map { "words-0$it" }, chapter.levels.map { it.id })
        assertEquals(15, chapter.words.size)
        assertEquals(15, chapter.words.map { it.id }.toSet().size)
        chapter.levels.flatMap { it.wordIds }.forEach { assertNotNull(it, chapter.word(it)) }
        assertEquals(listOf(3, 3, 3, 3, 3, 0), chapter.levels.map { it.wordIds.size })
        assertTrue(chapter.levels.last().review)
        assertEquals(listOf("Привет", "Пока", "Хорошо"), chapter.levels[0].wordIds.map { chapter.word(it)!!.word })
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
    fun `обычный уровень - этапы по порядку, задания по ТЗ`() {
        lessons.dropLast(1).forEachIndexed { i, l ->
            val order = l.stages.fold(listOf<LessonStage>()) { acc, s -> if (acc.lastOrNull() == s) acc else acc + s }
            val expected = listOf(LessonStage.WORDS_LEARN, LessonStage.WORDS_RECOGNIZE, LessonStage.WORDS_MATCH, LessonStage.WORDS_PRACTICE) +
                if (i > 0) listOf(LessonStage.WORDS_REVIEW) else emptyList()
            assertEquals("уровень ${i + 1}", expected, order)
            val by = l.exercises.zip(l.stages)
            fun count(stage: LessonStage, type: Class<*>) = by.count { it.second == stage && type.isInstance(it.first) }
            assertEquals(3, count(LessonStage.WORDS_LEARN, Exercise.WordIntro::class.java))
            assertEquals(3, count(LessonStage.WORDS_RECOGNIZE, Exercise.Recognize::class.java))
            assertEquals(2, count(LessonStage.WORDS_RECOGNIZE, Exercise.ChooseSign::class.java))
            assertEquals(1, count(LessonStage.WORDS_MATCH, Exercise.MatchPairs::class.java))
            assertEquals(2, count(LessonStage.WORDS_MATCH, Exercise.TrueFalse::class.java))
            assertEquals(3, count(LessonStage.WORDS_PRACTICE, Exercise.Practice::class.java))
            if (i > 0) {
                assertEquals(1, count(LessonStage.WORDS_REVIEW, Exercise.QuickRound::class.java))
                assertEquals(VocabularyLessonBuilder.MAX_REVIEW_CAMERA, count(LessonStage.WORDS_REVIEW, Exercise.Practice::class.java))
            }
            // «Соедини пары» — из трёх новых слов; «Верно или нет»: одно совпадает, одно нет.
            val match = l.exercises.filterIsInstance<Exercise.MatchPairs>().single()
            assertEquals(chapter.levels[i].wordIds.toSet(), match.pairs.map { it.itemId }.toSet())
            assertEquals(match.pairs.map { it.word }.toSet(), match.words.toSet())
            assertEquals(listOf(true, false), l.exercises.filterIsInstance<Exercise.TrueFalse>().map { it.isMatch })
        }
    }

    @Test
    fun `варианты - только из уже виденных слов, без повторов, верный ответ среди них`() {
        lessons.dropLast(1).forEachIndexed { i, l ->
            val words = seenWords(i)
            val signs = seen(i).map { it.gestureId }.toSet()
            l.exercises.forEach { e ->
                when (e) {
                    is Exercise.Recognize -> {
                        assertEquals(VocabularyLessonBuilder.OPTIONS, e.options.size)
                        assertEquals(e.options.size, e.options.toSet().size)
                        assertTrue(e.answer in e.options)
                        assertTrue(words.containsAll(e.options))
                    }
                    is Exercise.ChooseSign -> {
                        val ids = e.options.map { it.signId }
                        assertEquals(ids.size, ids.toSet().size)
                        assertTrue(e.answerSignId in ids)
                        assertTrue(signs.containsAll(ids))
                    }
                    is Exercise.TrueFalse -> assertTrue(e.shown in words && e.answer in words)
                    is Exercise.QuickRound -> e.items.forEach { q ->
                        assertEquals(2, q.options.toSet().size)
                        assertTrue(q.answer in q.options)
                        assertTrue(words.containsAll(q.options))
                        // В быстром раунде — только слова прошлых уровней.
                        assertTrue(q.itemId !in chapter.levels[i].wordIds)
                    }
                    else -> Unit
                }
            }
        }
    }

    @Test
    fun `уровень-повторение - пары ×3, быстрый раунд ×2, верно или нет ×3, каждое слово главы встречается`() {
        val l = lessons.last()
        assertTrue(l.stages.all { it == LessonStage.WORDS_REVIEW })
        assertEquals(3, l.exercises.count { it is Exercise.MatchPairs })
        assertEquals(2, l.exercises.count { it is Exercise.QuickRound })
        assertEquals(3, l.exercises.count { it is Exercise.TrueFalse })
        assertTrue(l.exercises.none { it is Exercise.WordIntro })
        // Распознаватель слов пока не знает — камеры нет.
        assertTrue(l.exercises.none { it is Exercise.Practice })
        assertEquals(chapter.words.map { it.id }.toSet(), l.exercises.flatMap { it.itemIds }.toSet())

        // Когда распознаватель узнает жест «Привет» — в повторении появится камера только на него.
        val privet = chapter.word("greet_privet")!!.gestureId
        val withCamera = VocabularyLessonBuilder.build(chapter, "words-06", setOf(privet))!!
        assertEquals(listOf("Привет"), withCamera.exercises.filterIsInstance<Exercise.Practice>().map { it.target })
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
    fun `проверка новых заданий`() {
        val l = lessons[1]
        val match = l.exercises.filterIsInstance<Exercise.MatchPairs>().single()
        assertTrue(Grader.grade(match, Answer.Items(emptyList())).correct)
        val bad = Grader.grade(match, Answer.Items(listOf("resp_da")))
        assertFalse(bad.correct)
        assertEquals(listOf("resp_da"), bad.wrongItemIds)

        val tf = l.exercises.filterIsInstance<Exercise.TrueFalse>()
        tf.forEach {
            assertTrue(Grader.grade(it, Answer.YesNo(it.isMatch)).correct)
            assertFalse(Grader.grade(it, Answer.YesNo(!it.isMatch)).correct)
        }

        val quick = l.exercises.filterIsInstance<Exercise.QuickRound>().single()
        assertTrue(Grader.grade(quick, Answer.Items(emptyList())).correct)
        assertFalse(Grader.grade(quick, Answer.Items(listOf(quick.items.first().itemId))).correct)
    }

    @Test
    fun `всё верно - урок без ошибок, каждое задание один раз`() {
        lessons.forEachIndexed { i, l ->
            val s = LessonSession(l, i.toLong())
            val shown = play(s)
            assertEquals(l.exercises.size, shown.size)
            val r = s.result()
            assertEquals(0, r.mistakesCorrected)
            assertTrue(r.unresolved.isEmpty())
            assertEquals(r.graded, r.correctFirstTry)
            assertEquals(s.total, s.done)
        }
    }

    @Test
    fun `ошибка в «Соедини пары» - задание возвращается через 2-3 задания и перемешано`() {
        val s = LessonSession(lessons[0], 7)
        val shown = play(s) { e, attempt -> if (e is Exercise.MatchPairs && attempt == 1) Answer.Items(listOf("greet_privet")) else null }
        val at = shown.indices.filter { shown[it] is Exercise.MatchPairs }
        assertEquals(2, at.size)
        assertTrue("между попытками ${at[1] - at[0] - 1} заданий", at[1] - at[0] - 1 in 2..3)
        val first = shown[at[0]] as Exercise.MatchPairs
        val again = shown[at[1]] as Exercise.MatchPairs
        assertTrue(first.pairs != again.pairs || first.words != again.words)
        assertEquals(first.pairs.toSet(), again.pairs.toSet())
        val r = s.result()
        assertEquals(1, r.mistakesCorrected)
        // Ошибся только в «Привет» — остальные слова пары не помечены.
        assertTrue(r.words.single { it.id == "greet_privet" }.needsPractice)
        assertFalse(r.words.single { it.id == "greet_poka" }.needsPractice)
    }

    @Test
    fun `ошибка в «Что за жест?» - верный ответ на другом месте`() {
        val s = LessonSession(lessons[0], 11)
        var target: String? = null
        val shown = play(s) { e, attempt ->
            if (e is Exercise.Recognize && attempt == 1 && target == null) {
                target = e.itemId
                Answer.Option(e.options.first { it != e.answer })
            } else null
        }
        val tries = shown.filterIsInstance<Exercise.Recognize>().filter { it.itemId == target }
        assertEquals(2, tries.size)
        assertNotEquals(tries[0].options.indexOf(tries[0].answer), tries[1].options.indexOf(tries[1].answer))
        assertEquals(tries[0].options.toSet(), tries[1].options.toSet())
    }

    @Test
    fun `ошибка в «Быстром раунде» - возвращаются только неверные видео`() {
        val s = LessonSession(lessons[1], 5)
        var wrongId: String? = null
        val shown = play(s) { e, attempt ->
            if (e is Exercise.QuickRound && attempt == 1) {
                wrongId = e.items.first().itemId
                Answer.Items(listOf(wrongId!!))
            } else null
        }
        val rounds = shown.filterIsInstance<Exercise.QuickRound>()
        assertEquals(2, rounds.size)
        assertEquals(listOf(wrongId), rounds[1].items.map { it.itemId })
    }

    @Test
    fun `ошибка в «Верно или нет» - при повторе показано другое слово`() {
        val s = LessonSession(lessons[0], 3)
        val shown = play(s) { e, attempt ->
            if (e is Exercise.TrueFalse && e.isMatch && attempt == 1) Answer.YesNo(false) else null
        }
        val first = shown.filterIsInstance<Exercise.TrueFalse>().first { it.isMatch }
        val again = shown.filterIsInstance<Exercise.TrueFalse>().filter { it.itemId == first.itemId }
        assertEquals(2, again.size)
        assertNotEquals(again[0].shown, again[1].shown)
    }

    @Test
    fun `в «Соедини пары» слова никогда не стоят ровно напротив своих видео`() {
        (0L until 50L).forEach { seed ->
            val shown = play(LessonSession(lessons[0], seed)) { e, a -> if (e is Exercise.MatchPairs && a == 1) Answer.Items(listOf("greet_poka")) else null }
            shown.filterIsInstance<Exercise.MatchPairs>().forEach { m ->
                assertNotEquals("seed $seed", m.pairs.map { it.word }, m.words)
            }
        }
    }

    @Test
    fun `не больше 3 попыток на задание, потом урок идёт дальше`() {
        val s = LessonSession(lessons[0], 9)
        val shown = play(s) { e, _ -> if (e is Exercise.MatchPairs) Answer.Items(listOf("resp_horosho")) else null }
        assertEquals(LessonSession.MAX_ATTEMPTS, shown.count { it is Exercise.MatchPairs })
        assertTrue(s.isFinished)
        assertEquals(1, s.result().unresolved.size)
    }

    @Test
    fun `один и тот же seed - тот же порядок и те же варианты`() {
        fun run(seed: Long) = play(LessonSession(lessons[2], seed)) { e, a -> if (e is Exercise.MatchPairs && a == 1) Answer.Items(listOf("pron_ya")) else null }
        assertEquals(run(42), run(42))
    }

    @Test
    fun `когда распознаватель подключат - неудача в камере возвращается позже и считается честно`() {
        val s = LessonSession(lessons[0], 3)
        var failed = false
        while (!s.isFinished) {
            when (val e = s.current!!) {
                is Exercise.Practice -> {
                    val ok = !(e.target == "Пока" && !failed)
                    if (!ok) failed = true
                    s.answer(Answer.Camera(CheckResult(ok, if (ok) 0.9f else 0.1f)))
                }
                else -> s.answer(right(e))
            }
            s.next()
        }
        val r = s.result()
        assertEquals(1, r.mistakesCorrected)
        assertEquals(r.graded - 1, r.correctFirstTry)
        assertTrue(r.words.single { it.id == "greet_poka" }.needsPractice)
    }

    @Test
    fun `видео появится - карточка, вопросы и камера покажут его без правок кода`() {
        val withVideo = chapter.copy(words = chapter.words.map { w ->
            if (w.id == "greet_privet") w.copy(media = VocabularyWord.Media(video = "privet.mp4")) else w
        })
        val l = VocabularyLessonBuilder.build(withVideo, "words-01")!!
        assertEquals("privet.mp4", l.exercises.filterIsInstance<Exercise.WordIntro>().first { it.card.id == "greet_privet" }.card.video)
        assertEquals("privet.mp4", l.exercises.filterIsInstance<Exercise.Practice>().first { it.target == "Привет" }.video)
        assertEquals("privet.mp4", l.exercises.filterIsInstance<Exercise.MatchPairs>().single().pairs.first { it.itemId == "greet_privet" }.video)
        // Пока видео нет — во всех вопросах заглушка.
        lessons[0].exercises.filterIsInstance<Exercise.Recognize>().forEach { assertEquals(LetterMaterials.PLACEHOLDER, it.video) }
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
    fun `глава 2 в курсе - шесть уровней с теми же id`() {
        val course = ContentParser.parseCourse(File("src/main/assets/mock/course-rsl.json").readText())
        val m = course.modules[1]
        assertEquals("first-words", m.id)
        assertFalse(m.stub)
        assertEquals(chapter.levels.map { it.id }, m.lessons.map { it.id })
        assertTrue(course.modules.drop(2).all { it.stub && it.lessons.isEmpty() })
    }
}
