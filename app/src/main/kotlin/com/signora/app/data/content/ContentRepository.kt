package com.signora.app.data.content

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
}

/**
 * Читает из assets:
 * - assets/lessons/<id>.json — настоящие уроки из content/lessons/ (зона Акботы, копируются при сборке);
 * - assets/mock/course-<язык>.json и assets/mock/lessons/<id>.json — MOCK DATA (зона app/).
 * Настоящий урок с тем же id всегда важнее демо.
 */
class AssetContentRepository(private val assets: AssetManager) : ContentRepository {
    private val mutex = Mutex()
    private val lessonCache = mutableMapOf<String, Lesson?>()
    private val courseCache = mutableMapOf<String, Course?>()

    override suspend fun course(language: String): Course? = mutex.withLock {
        courseCache.getOrPut(language) {
            io { read("$MOCK_DIR/course-$language.json")?.let { runCatching { ContentParser.parseCourse(it) }.getOrNull() } }
        }
    }

    override suspend fun availableLessonIds(language: String): Set<String> = io {
        (list(REAL_DIR) + list("$MOCK_DIR/lessons")).toSet()
    }

    override suspend fun lesson(id: String): Lesson? = mutex.withLock {
        lessonCache.getOrPut(id) {
            io {
                val text = read("$REAL_DIR/$id.json") ?: read("$MOCK_DIR/lessons/$id.json")
                text?.let { runCatching { ContentParser.parseLesson(it) }.getOrNull() }
            }
        }
    }

    override suspend fun realLessonIds(): Set<String> = io { list(REAL_DIR).toSet() }

    private fun list(dir: String): List<String> =
        assets.list(dir).orEmpty().filter { it.endsWith(".json") }.map { it.removeSuffix(".json") }

    private fun read(path: String): String? =
        runCatching { assets.open(path).bufferedReader().use { it.readText() } }.getOrNull()

    private suspend fun <T> io(block: () -> T): T = withContext(Dispatchers.IO) { block() }

    private companion object {
        const val REAL_DIR = "lessons"
        const val MOCK_DIR = "mock"
    }
}
