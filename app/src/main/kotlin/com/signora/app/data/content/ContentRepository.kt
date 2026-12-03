package com.signora.app.data.content

import com.signora.app.domain.model.LetterMaterial
import com.signora.app.domain.model.LetterMaterials
import com.signora.app.domain.model.LevelLessonBuilder
import com.signora.app.domain.model.VocabularyChapter
import com.signora.app.domain.model.VocabularyLessonBuilder
import android.content.res.AssetManager
import com.signora.app.domain.model.Course
import com.signora.app.domain.model.Lesson
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/** Откуда приложение берёт курс и уроки. Позже можно добавить загрузку с сервера. */
interface ContentRepository {
    suspend fun course(language: String): Course?
    /** id уроков, у которых есть файл (настоящий или демо). */
    suspend fun availableLessonIds(language: String): Set<String>
    suspend fun lesson(id: String): Lesson?
    /** id настоящих уроков курса (из content/lessons), без демо. */
    suspend fun realLessonIds(): Set<String> = emptySet()
    /** Жесты, для которых есть учебный материал в настоящих уроках (не демо, не заглушка). */
    suspend fun materialSignIds(): Set<String> = emptySet()
    /** Жесты, которые реально проверяет распознаватель (ИИ). */
    suspend fun recognizableSignIds(): Set<String> = emptySet()
    /** Жесты, у которых есть обучающее видео (не заглушка). */
    suspend fun videoSignIds(): Set<String> = emptySet()
    /** Уроки глав из слов (текстовые задания), их можно проходить. */
    suspend fun textLessonIds(): Set<String> = emptySet()
}

/**
 * Читает из assets:
 * - assets/lessons/<id>.json — настоящие уроки из content/lessons/ (зона Акботы, копируются при сборке);
 * - assets/mock/course-<язык>.json и assets/mock/lessons/<id>.json — MOCK DATA (зона app/).
 * Настоящий урок с тем же id всегда важнее демо.
 */
class AssetContentRepository(
    private val assets: AssetManager,
    /** Жесты, которые реально проверяет распознаватель (из RecognizerProvider.coverage). */
    private val recognizable: () -> Set<String> = { emptySet() },
) : ContentRepository {
    private val mutex = Mutex()
    private val lessonCache = mutableMapOf<String, Lesson?>()
    private val courseCache = mutableMapOf<String, Course?>()

    override suspend fun course(language: String): Course? = mutex.withLock {
        courseCache.getOrPut(language) {
            io { read("$MOCK_DIR/course-$language.json")?.let { runCatching { ContentParser.parseCourse(it) }.getOrNull() } }
        }
    }

    override suspend fun availableLessonIds(language: String): Set<String> {
        val files = io { (list(REAL_DIR) + list("$MOCK_DIR/lessons")).toSet() }
        // Уровни алфавита: можно пройти, если хотя бы у одной буквы есть учебный материал
        // или её проверяет распознаватель (видео для этого не обязательно).
        val signs = materialSignIds() + recognizableSignIds()
        val levels = course(language)?.modules.orEmpty().flatMap { it.lessons }
            .filter { l -> l.letters.isNotEmpty() && l.letters.any { it.signId in signs } }.map { it.id }
        return files + levels + textLessonIds()
    }

    /**
     * Урок уровня алфавита собирается из материала настоящих уроков (LevelLessonBuilder):
     * один урок на три буквы. Остальные уроки — из файла (настоящий важнее демо).
     */
    override suspend fun lesson(id: String): Lesson? {
        val course = course("rsl")
        val level = course?.let { LevelLessonBuilder.findLevel(it, id) }
        if (level != null) return LevelLessonBuilder.build(
            level.first, level.second, course.language, materials(), recognizableSignIds(),
            previous = LevelLessonBuilder.previousLetters(course, id),
        )
        // Уровень главы из слов: собираем из словаря (content/vocabulary).
        vocabularies().firstOrNull { v -> v.levels.any { it.id == id } }?.let { return VocabularyLessonBuilder.build(it, id, recognizableSignIds()) }
        return file(id)
    }

    private var vocabularyCache: List<VocabularyChapter>? = null

    /** Словари глав из слов: json-файлы в assets/vocabulary (копия content/vocabulary). Битый файл пропускаем. */
    private suspend fun vocabularies(): List<VocabularyChapter> = vocabularyCache ?: io {
        list(VOCAB_DIR).mapNotNull { name -> read("$VOCAB_DIR/$name.json")?.let { runCatching { VocabularyParser.parse(it) }.getOrNull() } }
    }.also { vocabularyCache = it }

    override suspend fun textLessonIds(): Set<String> = vocabularies().flatMap { v -> v.levels.map { it.id } }.toSet()

    private suspend fun file(id: String): Lesson? = mutex.withLock {
        lessonCache.getOrPut(id) {
            io {
                val text = read("$REAL_DIR/$id.json") ?: read("$MOCK_DIR/lessons/$id.json")
                text?.let { runCatching { ContentParser.parseLesson(it) }.getOrNull() }
            }
        }
    }

    private var materialCache: Map<String, LetterMaterial>? = null

    /** Материал по жестам из настоящих уроков (content/lessons). Читается один раз. */
    private suspend fun materials(): Map<String, LetterMaterial> = materialCache ?: run {
        val real = realLessonIds().mapNotNull { id ->
            io { read("$REAL_DIR/$id.json")?.let { runCatching { ContentParser.parseLesson(it) }.getOrNull() } }
        }
        LetterMaterials.index(real).also { materialCache = it }
    }

    override suspend fun materialSignIds(): Set<String> = materials().keys

    override suspend fun recognizableSignIds(): Set<String> = io { recognizable() }

    override suspend fun videoSignIds(): Set<String> =
        materials().filterValues { it.video != LetterMaterials.PLACEHOLDER }.keys

    override suspend fun realLessonIds(): Set<String> = io { list(REAL_DIR).toSet() }

    private fun list(dir: String): List<String> =
        assets.list(dir).orEmpty().filter { it.endsWith(".json") }.map { it.removeSuffix(".json") }

    private fun read(path: String): String? =
        runCatching { assets.open(path).bufferedReader().use { it.readText() } }.getOrNull()

    private suspend fun <T> io(block: () -> T): T = withContext(Dispatchers.IO) { block() }

    private companion object {
        const val REAL_DIR = "lessons"
        const val VOCAB_DIR = "vocabulary"
        const val MOCK_DIR = "mock"
    }
}
