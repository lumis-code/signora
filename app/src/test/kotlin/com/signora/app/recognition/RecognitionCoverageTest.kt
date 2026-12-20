package com.signora.app.recognition

import com.signora.app.data.content.ContentParser
import com.signora.app.domain.model.Exercise
import com.signora.app.domain.model.LetterMaterials
import com.signora.app.domain.model.LevelLessonBuilder
import com.signora.app.domain.session.Answer
import com.signora.app.domain.session.LessonSession
import com.signora.app.domain.session.TestAnswers
import com.signora.app.domain.check.CheckResult
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * Связь 33 букв курса с моделью Алихана (настоящие файлы репозитория: курс, content/signs.csv,
 * labels.json модели) и уроки уровней с распознаванием, но без видео.
 */
class RecognitionCoverageTest {
    private val course = ContentParser.parseCourse(File("src/main/assets/mock/course-rsl.json").readText())
    private val letters = course.modules.first().lessons.flatMap { it.letters }
    private val labels = File("../recognition/src/main/assets/models/alphabet_v2.labels.json").readText()
    private val realCsv = File("../content/signs.csv").readText()
    private val realA = ContentParser.parseLesson(File("../content/lessons/alphabet-01.json").readText())

    /** signs.csv со строками для всех 33 букв — как их предлагается добавить (gloss_ru = буква). */
    private val fullCsv = "signId,language,gloss_ru,gloss_kz,category,difficulty,video,verified_by\n" +
        letters.joinToString("\n") { "${it.signId},rsl,${it.char},,alphabet,1,placeholder," }

    @Test
    fun `модель знает все 33 буквы курса`() {
        val coverage = RecognitionCoverage.compute(fullCsv, labels)
        assertEquals(33, coverage.size)
        // Каждая буква курса связана с классом модели с тем же именем, без путаницы.
        letters.forEach { assertEquals(it.char, coverage[it.signId]) }
        assertEquals(33, coverage.values.toSet().size)
    }

    @Test
    fun `по content signs csv распознаются все 33 буквы курса`() {
        val coverage = RecognitionCoverage.compute(realCsv, labels)
        letters.forEach { assertEquals(it.signId, it.char, coverage[it.signId]) }
    }

    @Test
    fun `слова главы 2 проверяет модель слов, буквы остаются у модели букв`() {
        val words = File("../recognition/src/main/assets/models/words_v2.labels.json").readText()
        val coverage = RecognitionCoverage.computeAll(realCsv, listOf(labels, words))
        // signId слова, пока нет gesture.signId, = id слова в first-words.json.
        val vocabulary = kotlinx.serialization.json.Json.parseToJsonElement(
            File("../content/vocabulary/first-words.json").readText(),
        ) as kotlinx.serialization.json.JsonObject
        val ids = (vocabulary["words"] as kotlinx.serialization.json.JsonArray)
            .map { (it as kotlinx.serialization.json.JsonObject)["id"].toString().trim('"') }
        assertEquals(15, ids.size)
        // «нет» и «спасибо» в Slovo нет: модель words_v2 их не знает, в уроке это тренировка без проверки ИИ.
        val withoutModel = setOf("resp_net", "polite_spasibo")
        assertTrue(ids.containsAll(withoutModel))
        ids.filter { it !in withoutModel }.forEach { assertNotNull("слово $it без распознавания", coverage[it]) }
        withoutModel.forEach { assertNull("слово $it модель не знает", coverage[it]) }
        assertEquals("я", coverage["pron_ya"])
        assertEquals("Я", coverage["letter_ya"])
        letters.forEach { assertEquals(it.signId, it.char, coverage[it.signId]) }
        assertEquals(33 + 13, coverage.size)
    }

    @Test
    fun `чужой язык, незнакомый жест и no_event не считаются`() {
        val csv = """
            signId,language,gloss_ru,gloss_kz
            letter_a,kzsl,А,
            word_hello,rsl,ПРИВЕТ,
            nothing,rsl,no_event,
            "letter_b",rsl,"Б",
        """.trimIndent()
        assertEquals(mapOf("letter_b" to "Б"), RecognitionCoverage.compute(csv, labels))
        assertTrue(RecognitionCoverage.compute(csv, "не json").isEmpty())
        assertTrue(RecognitionCoverage.compute("", labels).isEmpty())
    }

    // ---------- уроки с распознаванием, но без видео ----------

    private val recognizable = RecognitionCoverage.compute(fullCsv, labels).keys
    private val materials = LetterMaterials.index(listOf(realA))
    private val levels = course.modules.first().lessons

    @Test
    fun `с распознаванием открываются все 11 уровней, без видео`() {
        levels.forEachIndexed { i, lv ->
            val lesson = LevelLessonBuilder.build(lv, i + 1, "rsl", materials, recognizable)
            assertNotNull(lv.id, lesson); lesson!!
            val intro = lesson.exercises.first() as Exercise.LetterIntro
            assertTrue(intro.cards.all { it.available })
            // Видео нигде не выдумано: у всех букв его пока нет.
            assertTrue(intro.cards.all { it.video == null })
            val practice = lesson.exercises.filterIsInstance<Exercise.Practice>()
            assertEquals(lv.letters.map { it.char }, practice.map { it.target })
            assertTrue(lesson.exercises.none { it is Exercise.MaterialPending })
            assertTrue(lesson.level!!.letters.all { it.available && it.recognizable && !it.hasVideo })
        }
    }

    @Test
    fun `буквы модели - в вопросах и играх, видео заглушка, варианты только из виденных букв`() {
        levels.forEachIndexed { i, lv ->
            val prev = levels.take(i).flatMap { it.letters }
            val l = LevelLessonBuilder.build(lv, i + 1, "rsl", materials, recognizable, previous = prev)!!
            val seen = (prev + lv.letters).map { it.char }.toSet()
            val own = lv.letters.map { it.signId }.toSet()
            // Вопрос «что означает жест» на каждую букву уровня, «Найди жест» × 2, пары и «Верно или нет» × 2.
            assertEquals(lv.id, own, l.exercises.filterIsInstance<Exercise.Recognize>().map { it.signId }.toSet())
            assertEquals(2, l.exercises.count { it is Exercise.ChooseSign })
            assertEquals(1, l.exercises.count { it is Exercise.MatchPairs })
            assertEquals(2, l.exercises.count { it is Exercise.TrueFalse })
            assertEquals(if (i == 0) 0 else 1, l.exercises.count { it is Exercise.QuickRound })
            l.exercises.forEach { e ->
                when (e) {
                    is Exercise.Recognize -> { assertEquals(3, e.options.toSet().size); assertTrue(seen.containsAll(e.options)); assertTrue(e.answer in e.options) }
                    is Exercise.ChooseSign -> assertEquals(3, e.options.map { it.signId }.toSet().size)
                    is Exercise.TrueFalse -> assertTrue(e.shown in seen)
                    is Exercise.QuickRound -> e.items.forEach { q ->
                        assertTrue(q.signId !in own) // только буквы прошлых уровней
                        assertTrue(seen.containsAll(q.options) && q.answer in q.options)
                    }
                    else -> Unit
                }
            }
            // Видео у букв без урока не выдумано.
            assertTrue(l.exercises.filterIsInstance<Exercise.MatchPairs>().single().pairs.all { it.video == LetterMaterials.PLACEHOLDER })
            // Камера не изменилась: каждая буква уровня по порядку.
            assertEquals(lv.letters.map { it.char }, l.exercises.filterIsInstance<Exercise.Practice>().map { it.target })
        }
    }

    @Test
    fun `без урока и без распознавания уровень не открывается`() {
        assertNull(LevelLessonBuilder.build(levels[1], 2, "rsl", materials, emptySet()))
    }

    @Test
    fun `неудача у камеры не засчитывается, можно сразу ещё раз, но не больше трёх попыток`() {
        val l2 = LevelLessonBuilder.build(levels[1], 2, "rsl", materials, recognizable)!!
        val s = LessonSession(l2, 1)
        // Знакомство и этап 2 — верно, до камеры.
        while (s.current !is Exercise.Practice) { s.answer(TestAnswers.right(s.current!!)); s.next() }
        val first = s.current as Exercise.Practice
        // Неопределённый результат (рука не видна) — не «верно».
        val g = s.answer(Answer.Camera(CheckResult(recognized = false, confidence = 0.1f, hints = listOf("Руку почти не видно."))))
        assertFalse(g.correct)
        assertTrue(s.canRetryNow)
        assertTrue(s.retryNow())
        assertEquals(first, s.current)
        assertEquals(2, s.currentAttempt)
        s.answer(Answer.Camera(CheckResult(false, 0.2f)))
        assertTrue(s.retryNow())
        s.answer(Answer.Camera(CheckResult(false, 0.2f)))
        // Третья попытка тоже неудачна — больше «ещё раз» нет, урок идёт дальше.
        assertFalse(s.canRetryNow)
        assertFalse(s.retryNow())
        s.next()
        while (!s.isFinished) {
            when (val e = s.current!!) {
                is Exercise.Practice -> s.answer(Answer.Camera(CheckResult(true, 0.9f)))
                else -> s.answer(TestAnswers.right(e))
            }
            s.next()
        }
        val r = s.result()
        assertEquals(1, r.unresolved.size)
        val failed = r.letters.single { it.signId == first.signId }
        assertFalse(failed.aiVerified)
        assertTrue(failed.aiAttempted)
        assertTrue(r.letters.filter { it.signId != first.signId }.all { it.aiVerified })
        // Точность с первого раза: ошиблись только в одной камере — повторы её не завышают.
        assertEquals(r.graded - 1, r.correctFirstTry)
    }

    @Test
    fun `все 11 уровней проходятся до конца по настоящему signs csv, без видео`() {
        val real = RecognitionCoverage.compute(realCsv, labels).keys
        levels.forEachIndexed { i, lv ->
            val lesson = LevelLessonBuilder.build(lv, i + 1, "rsl", materials, real, previous = levels.take(i).flatMap { it.letters })
            assertNotNull(lv.id, lesson)
            val s = LessonSession(lesson!!, i.toLong())
            var guard = 0
            while (!s.isFinished) {
                check(guard++ < 100)
                when (val e = s.current) {
                    is Exercise.Practice -> s.answer(Answer.Camera(CheckResult(true, 0.9f)))
                    else -> s.answer(TestAnswers.right(e!!))
                }
                s.next()
            }
            val r = s.result()
            assertEquals(lv.id, r.lessonId)
            assertTrue(r.letters.all { it.aiVerified })
        }
    }
}
