package com.signora.app.data.lesson

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/**
 * Читает JSON урока. Неизвестный `type` упражнения пропускаем, не падаем:
 * так старое приложение не ломается от новых уроков (правило из контракта).
 */
object LessonParser {
    private val json = Json { ignoreUnknownKeys = true }

    fun parse(text: String): Lesson {
        val root = json.parseToJsonElement(text).jsonObject
        return Lesson(
            id = root.string("id") ?: error("У урока нет id"),
            title = root.string("title") ?: "",
            language = root.string("language") ?: "rsl",
            exercises = (root["exercises"] as? JsonArray).orEmpty()
                .mapNotNull { (it as? JsonObject)?.let(::parseExercise) },
        )
    }

    private fun parseExercise(obj: JsonObject): Exercise? {
        val signId = obj.string("signId") ?: return null
        val video = obj.string("video") ?: PLACEHOLDER_VIDEO
        return when (obj.string("type")) {
            "watch_and_pick" -> {
                val options = obj["options"]?.jsonArray?.mapNotNull { (it as? JsonPrimitive)?.content }
                val answer = obj.string("answer")
                if (options.isNullOrEmpty() || answer == null) null
                else Exercise.WatchAndPick(signId, video, options, answer)
            }
            "repeat_on_camera" -> Exercise.RepeatOnCamera(signId, video, obj.string("mascotHint"))
            else -> null // неизвестный тип: пропускаем
        }
    }

    private fun JsonObject.string(key: String): String? =
        (this[key] as? JsonPrimitive)?.takeIf { it.isString }?.jsonPrimitive?.content
}
