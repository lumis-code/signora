package com.signora.app.domain.session

import com.signora.app.data.content.ContentParser
import com.signora.app.domain.model.Exercise
import com.signora.app.domain.model.Lesson
import com.signora.app.domain.model.LessonStage
import com.signora.app.domain.model.LetterMaterials
import com.signora.app.domain.model.LevelLessonBuilder
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** Урок уровня: один урок на 3 буквы, пять этапов, честный материал, отложенный повтор, случайный порядок. */
class UnifiedLevelLessonTest {
    private val course = ContentParser.parseCourse(File("src/main/assets/mock/course-rsl.json").readText())
    private val levels = course.modules.first().lessons
    private val realA = ContentParser.parseLesson(File("../content/lessons/alphabet-01.json").readText())

    /** «Будущий» настоящий урок для проверки: как если бы Акбота добавила материал для букв. */
    private fun realLesson(vararg letters: Pair<String, String>) = Lesson(
        "future", "future", "rsl", mock = false,
        exercises = letters.flatMap { (sign, char) ->
            listOf(
                Exercise.Recognize(sign, "v_$sign.mp4", listOf("А", char).distinct() + "Я", char, "Объяснение $char"),
                Exercise.Practice(sign, "v_$sign.mp4", "Покажи $char", null),
            )
        },
    )

    private fun level1(vararg extra: Lesson) =
        LevelLessonBuilder.build(levels[0], 1, "rsl", LetterMaterials.index(listOf(realA) + extra))!!

    // ---------- состав урока ----------

    @Test
    fun `уровень 1 - один урок alphabet-01 из пяти этапов`() {
        val l = level1()
        assertEquals("alphabet-01", l.id)
        assertEquals(
            listOf(LessonStage.LEARN, LessonStage.RECOGNIZE, LessonStage.PRACTICE, LessonStage.PRACTICE, LessonStage.PRACTICE, LessonStage.REVIEW),
            l.stages,
        )
        val intro = l.exercises.first() as Exercise.LetterIntro
        assertEquals(listOf("А", "Б", "В"), intro.cards.map { it.char })
        assertEquals(listOf(true, false, false), intro.cards.map { it.available })
        // У букв без материала нет ни видео, ни описания.
        assertTrue(intro.cards.drop(1).all { it.video == null && it.explanation == null })
        assertEquals(1, l.level!!.number)
        assertEquals(listOf("А"), l.level!!.withMaterial.map { it.char })
    }

    @Test
    fun `камера - буквы по порядку, без материала не просим показать жест`() {
        val practice = level1().let { l -> l.exercises.filterIndexed { i, _ -> l.stages[i] == LessonStage.PRACTICE } }
        val a = practice[0] as Exercise.Practice
        assertEquals("А", a.target)
        assertEquals("Покажи букву А перед камерой", a.hint)
        assertEquals(listOf("Б", "В"), practice.drop(1).map { (it as Exercise.MaterialPending).char })
    }

    @Test
    fun `с одной буквой - вопрос автора урока, без выдуманных вариантов`() {
        val q = level1().exercises.filterIsInstance<Exercise.Recognize>()
        assertEquals(2, q.size) // этап 2 и повторение
        q.forEach {
            assertEquals("letter_a", it.signId)
            assertEquals("А", it.answer)
            assertEquals(listOf("А", "Б", "В"), it.options) // варианты из урока Акботы
        }
    }

    @Test
    fun `уровень без материала не собирается`() {
        val materials = LetterMaterials.index(listOf(realA))
        levels.drop(1).forEach { assertNull(it.id, LevelLessonBuilder.build(it, 2, "rsl", materials)) }
    }

    @Test
    fun `новый файл урока сам добавляет материал букве`() {
        val l = level1(realLesson("letter_b" to "Б"))
        assertEquals(listOf("А", "Б"), l.level!!.withMaterial.map { it.char })
        val questions = l.exercises.filterIsInstance<Exercise.Recognize>()
        // Две буквы с материалом — различаем их друг с другом: варианты только А и Б.
        // Вопрос на каждую в этапе 2, в повторении — игры.
        assertEquals(2, questions.size)
        questions.forEach { assertEquals(setOf("А", "Б"), it.options.toSet()) }
        assertTrue(l.exercises.filterIsInstance<Exercise.Practice>().any { it.target == "Б" && it.video == "v_letter_b.mp4" })
        assertEquals(listOf("В"), l.exercises.filterIsInstance<Exercise.MaterialPending>().map { it.char })
    }

    @Test
    fun `ничего не выдумано - все вопросы и камера только по буквам с материалом`() {
        val materials = LetterMaterials.index(listOf(realA, realLesson("letter_g" to "Г")))
        levels.mapIndexedNotNull { i, lv -> LevelLessonBuilder.build(lv, i + 1, "rsl", materials) }.forEach { l ->
            l.exercises.filter { it is Exercise.Recognize || it is Exercise.Practice }
                .forEach { assertTrue(it.signIds.single() in materials.keys) }
        }
        // Г — уровень 2, у которого одна буква с материалом и чужие варианты (А, Г, Я) из «урока»:
        // вариант Я не из уровня, но автор урока его дал — это его вопрос.
        val l2 = LevelLessonBuilder.build(levels[1], 2, "rsl", materials)
        assertNotNull(l2)
    }

    @Test
    fun `демо-уроки не дают материал`() {
        val demo = realLesson("letter_b" to "Б").copy(mock = true)
        assertFalse("letter_b" in LetterMaterials.index(listOf(demo)))
    }

    // ---------- случайный порядок ----------

    private val full = level1(realLesson("letter_b" to "Б", "letter_v" to "В"))

    @Test
    fun `одно зерно - один и тот же урок, разные зёрна - разный порядок`() {
        assertEquals(AttemptOrder.prepare(full, 7), AttemptOrder.prepare(full, 7))
        val orders = (1L..30L).map { seed ->
            AttemptOrder.prepare(full, seed).exercises.filterIsInstance<Exercise.Recognize>().map { it.answer }
        }.toSet()
        assertTrue("порядок вопросов не меняется", orders.size > 1)
    }

    @Test
    fun `варианты перемешаны, без повторов, верный ответ на месте`() {
        val positions = mutableSetOf<Int>()
        (1L..30L).forEach { seed ->
            val l = AttemptOrder.prepare(full, seed)
            l.exercises.filterIsInstance<Exercise.Recognize>().forEach { q ->
                assertEquals(q.options.size, q.options.toSet().size)
                assertTrue(q.answer in q.options)
                assertEquals(setOf("А", "Б", "В"), q.options.toSet())
                positions += q.options.indexOf(q.answer)
            }
            // Этапы не перепутаны: знакомство первым, камера по порядку букв.
            assertEquals(full.stages, l.stages)
            assertTrue(l.exercises.first() is Exercise.LetterIntro)
            assertEquals(listOf("А", "Б", "В"), l.exercises.filterIsInstance<Exercise.Practice>().map { it.target })
        }
        assertEquals(setOf(0, 1, 2), positions)
    }

    @Test
    fun `игры главы 2 - найди жест в этапе 2, пары и верно или нет в повторении`() {
        val by = full.exercises.zip(full.stages)
        fun count(stage: LessonStage, type: Class<*>) = by.count { it.second == stage && type.isInstance(it.first) }
        assertEquals(3, count(LessonStage.RECOGNIZE, Exercise.Recognize::class.java))
        assertEquals(2, count(LessonStage.RECOGNIZE, Exercise.ChooseSign::class.java))
        assertEquals(3, count(LessonStage.PRACTICE, Exercise.Practice::class.java))
        assertEquals(1, count(LessonStage.REVIEW, Exercise.MatchPairs::class.java))
        assertEquals(2, count(LessonStage.REVIEW, Exercise.TrueFalse::class.java))
        // На уровне 1 прошлых букв нет — «Быстрого раунда» нет.
        assertEquals(0, count(LessonStage.REVIEW, Exercise.QuickRound::class.java))
        val match = full.exercises.filterIsInstance<Exercise.MatchPairs>().single()
        assertEquals(listOf("А", "Б", "В"), match.pairs.map { it.word })
        assertEquals(listOf(true, false), full.exercises.filterIsInstance<Exercise.TrueFalse>().map { it.isMatch })
        // Видео настоящее из урока, а не выдуманное.
        assertEquals("v_letter_b.mp4", match.pairs[1].video)
    }

    @Test
    fun `повторение и различение идут в разном порядке`() {
        (1L..30L).forEach { seed ->
            val l = AttemptOrder.prepare(full, seed)
            assertEquals(full.stages, l.stages)
            val review = l.exercises.filterIndexed { i, _ -> l.stages[i] == LessonStage.REVIEW }
            assertEquals(3, review.size)
        }
        val orders = (1L..30L).map { seed ->
            AttemptOrder.prepare(full, seed).let { l -> l.exercises.filterIndexed { i, _ -> l.stages[i] == LessonStage.REVIEW }.map { it.type } }
        }.toSet()
        assertTrue("порядок игр в повторении не меняется", orders.size > 1)
    }

    // ---------- отложенный повтор ошибок ----------

    /** Пройти урок: [wrong] решает, ответить ли неверно. Возвращает порядок показанных жестов вопросов. */
    private fun play(
        s: LessonSession,
        wrongGames: Boolean = false,
        wrong: (Exercise.Recognize, Int) -> Boolean,
    ): List<Pair<String, Int>> {
        val shown = mutableListOf<Pair<String, Int>>()
        var guard = 0
        while (!s.isFinished) {
            check(guard++ < 100) { "бесконечный урок" }
            when (val e = s.current!!) {
                is Exercise.Recognize -> {
                    shown += e.signId to s.currentAttempt
                    val pick = if (wrong(e, s.currentAttempt)) e.options.first { it != e.answer } else e.answer
                    s.answer(Answer.Option(pick))
                }
                is Exercise.Practice -> { shown += "camera:${e.signId}" to 0; s.answer(Answer.Practiced) }
                else -> {
                    if (e.graded) shown += "${e.type}:${e.itemIds.joinToString()}" to s.currentAttempt
                    s.answer(if (wrongGames) TestAnswers.wrong(e) else TestAnswers.right(e))
                }
            }
            s.next()
        }
        return shown
    }

    @Test
    fun `ошибка возвращается не сразу, а через другие задания`() {
        repeat(20) { seed ->
            val s = LessonSession(full, seed.toLong())
            var failed: String? = null
            val shown = play(s) { q, attempt ->
                if (failed == null && attempt == 1) { failed = q.signId; true } else false
            }
            val first = shown.indexOfFirst { it.first == failed }
            val retry = shown.indexOfFirst { it.first == failed && it.second > 1 }
            assertTrue("повтор есть", retry > first)
            assertTrue("повтор не сразу: $shown", retry - first >= 2)
            val r = s.result()
            assertEquals(1, r.mistakesCorrected)
            assertTrue(r.unresolved.isEmpty())
            // Повтор не завышает точность с первого раза.
            assertEquals(r.graded - 1, r.correctFirstTry)
            assertEquals(r.graded, r.solved)
        }
    }

    @Test
    fun `всегда неверно - не больше трёх попыток и урок заканчивается`() {
        val s = LessonSession(full, 3)
        val shown = play(s, wrongGames = true) { _, _ -> true }
        shown.filter { !it.first.startsWith("camera") }.groupBy { it.first }.values.forEach { list ->
            // У каждого задания не больше 3 попыток.
            assertTrue(list.size <= LessonSession.MAX_ATTEMPTS)
        }
        val r = s.result()
        assertEquals(0, r.correctFirstTry)
        assertEquals(0, r.mistakesCorrected)
        assertTrue(r.unresolved.isNotEmpty())
        assertEquals(0, r.solved)
    }

    @Test
    fun `одинаковое зерно и ответы - одинаковый ход урока`() {
        val strategy = { q: Exercise.Recognize, attempt: Int -> q.signId == "letter_b" && attempt == 1 }
        assertEquals(play(LessonSession(full, 11), wrong = strategy), play(LessonSession(full, 11), wrong = strategy))
    }

    @Test
    fun `с одной буквой ошибку исправляет вопрос из повторения`() {
        val s = LessonSession(level1(), 5)
        val shown = play(s) { _, attempt -> attempt == 1 }
        // Вопрос этапа 2 неверно → повтором становится вопрос из «Повторения», лишней копии нет.
        assertEquals(listOf("letter_a" to 1, "letter_a" to 2), shown.filter { !it.first.startsWith("camera") })
        val r = s.result()
        assertEquals(1, r.graded)
        assertEquals(0, r.correctFirstTry)
        assertEquals(1, r.mistakesCorrected)
    }

    // ---------- итог ----------

    @Test
    fun `итог по буквам - только реальные ответы, буквы без материала отдельно`() {
        val s = LessonSession(level1(), 1)
        play(s) { _, _ -> false }
        val r = s.result()
        assertEquals(listOf("А", "Б", "В"), r.letters.map { it.char })
        val a = r.letters[0]
        assertEquals(2, a.questions)
        assertEquals(2, a.correctFirstTry)
        assertTrue(a.practised)
        r.letters.drop(1).forEach { assertFalse(it.available); assertEquals(0, it.questions); assertFalse(it.practised) }
        assertEquals(setOf("letter_a"), r.practisedSignIds)
        assertEquals(s.total, s.done)
    }

    @Test
    fun `тренировка без ИИ пишется в журнал отдельным типом`() {
        val types = mutableListOf<String>()
        val s = LessonSession(level1(), 1, onAttempt = { types += it.exerciseType })
        play(s) { _, _ -> false }
        assertTrue(LessonSession.PRACTICE_SELF in types)
        assertFalse("practice" in types)
        // Знакомство и «материал готовится» в журнал попыток не попадают.
        assertFalse("letter_intro" in types || "material_pending" in types)
    }

    @Test
    fun `камера с ИИ - подсказка после неудачи, засчитано ИИ отдельно от тренировки`() {
        val s = LessonSession(level1(), 2)
        var failedOnce = false
        while (!s.isFinished) {
            when (val e = s.current!!) {
                is Exercise.Recognize -> s.answer(Answer.Option(e.answer))
                is Exercise.Practice -> {
                    val ok = failedOnce
                    val g = s.answer(Answer.Camera(com.signora.app.domain.check.CheckResult(ok, if (ok) 0.9f else 0.2f, hints = if (ok) emptyList() else listOf("Руку почти не видно."))))
                    assertTrue(g.aiChecked)
                    if (!ok) { assertEquals(listOf("Руку почти не видно."), g.hints); failedOnce = true }
                }
                else -> s.answer(Answer.Acknowledge)
            }
            s.next()
        }
        val r = s.result()
        // Неудача у камеры вернулась позже, со второй попытки ИИ засчитал.
        assertTrue(failedOnce)
        assertEquals(setOf("letter_a"), r.aiVerifiedSignIds)
        assertTrue(r.letters[0].aiVerified)
        assertTrue(r.letters[0].practised)
        assertEquals(1, r.mistakesCorrected)
    }
}
