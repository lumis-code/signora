package com.signora.app.data.lesson

import android.content.res.AssetManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Откуда приложение берёт уроки. Сейчас из assets, позже можно добавить загрузку с сервера. */
interface LessonRepository {
    /** id всех уроков, которые есть в приложении. */
    suspend fun availableLessonIds(): Set<String>

    /** Урок по id или null, если такого файла нет или он сломан. */
    suspend fun lesson(id: String): Lesson?
}

/** Уроки из assets/lessons/ (туда при сборке копируется content/lessons/). */
class AssetLessonRepository(private val assets: AssetManager) : LessonRepository {
    private val cache = mutableMapOf<String, Lesson>()

    override suspend fun availableLessonIds(): Set<String> = withContext(Dispatchers.IO) {
        assets.list(DIR).orEmpty()
            .filter { it.endsWith(".json") }
            .map { it.removeSuffix(".json") }
            .toSet()
    }

    override suspend fun lesson(id: String): Lesson? = withContext(Dispatchers.IO) {
        cache[id] ?: runCatching {
            assets.open("$DIR/$id.json").bufferedReader().use { LessonParser.parse(it.readText()) }
        }.getOrNull()?.also { cache[id] = it }
    }

    private companion object {
        const val DIR = "lessons"
    }
}
