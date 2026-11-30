package com.signora.app.data.content

import com.signora.app.domain.model.LetterRef
import com.signora.app.domain.model.ConversationTurn
import com.signora.app.domain.model.Course
import com.signora.app.domain.model.CourseModule
import com.signora.app.domain.model.Exercise
import com.signora.app.domain.model.Lesson
import com.signora.app.domain.model.LessonRef
import com.signora.app.domain.model.SignOption
import com.signora.app.domain.profile.LearningGoal
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull

/**
 * Читает JSON уроков и курса.
 *
 * Понимает и формат урока v1 (общий контракт docs/contracts/lesson-format.md:
 * watch_and_pick, repeat_on_camera), и предложенный v2 (6 типов, explanation, mock).
 * v2 пока используют только демо-файлы в app/src/main/assets/mock/.
 * Неизвестный тип задания пропускаем, не падаем.
 */
object ContentParser {
    private val json = Json { ignoreUnknownKeys = true }

    fun parseLesson(text: String): Lesson {
        val root = json.parseToJsonElement(text) as JsonObject
        return Lesson(
            id = root.str("id") ?: error("У урока нет id"),
            title = root.str("title") ?: "",
            language = root.str("language") ?: "rsl",
            mock = root.bool("mock"),
            exercises = root.arr("exercises").mapNotNull { (it as? JsonObject)?.let(::parseExercise) },
        )
    }

    fun parseCourse(text: String): Course {
        val root = json.parseToJsonElement(text) as JsonObject
        return Course(
            id = root.str("id") ?: error("У курса нет id"),
            language = root.str("language") ?: "rsl",
            title = root.str("title") ?: "",
            mock = root.bool("mock"),
            demoLessonIds = root.strings("demoLessons"),
            modules = root.arr("modules").mapNotNull { m ->
                val o = m as? JsonObject ?: return@mapNotNull null
                CourseModule(
                    id = o.str("id") ?: return@mapNotNull null,
                    title = o.str("title") ?: "",
                    description = o.str("description") ?: "",
                    outcomes = o.strings("outcomes"),
                    goals = o.strings("goals").mapNotNull { g -> LearningGoal.entries.firstOrNull { it.name == g } }.toSet(),
                    stub = o.bool("stub"),
                    lessons = o.arr("lessons").mapNotNull { l ->
                        val lo = l as? JsonObject ?: return@mapNotNull null
                        LessonRef(
                            lo.str("id") ?: return@mapNotNull null,
                            lo.str("title") ?: "",
                            lo.str("goal"),
                            // Необязательное поле: буквы уровня (символ + id жеста).
                            letters = lo.arr("letters").mapNotNull { x ->
                                val xo = x as? JsonObject ?: return@mapNotNull null
                                LetterRef(
                                    xo.str("char") ?: return@mapNotNull null,
                                    xo.str("sign") ?: return@mapNotNull null,
                                    // Старый id урока одной буквы (для совместимости прогресса).
                                    xo.str("legacyLesson") ?: xo.str("lesson") ?: "",
                                )
                            },
                        )
                    },
                )
            },
        )
    }

    private fun parseExercise(o: JsonObject): Exercise? {
        val video = o.str("video") ?: "placeholder"
        val explanation = o.str("explanation")
        return when (o.str("type")) {
            "watch_learn" -> Exercise.WatchLearn(
                signId = o.str("signId") ?: return null,
                video = video,
                meaning = o.str("meaning") ?: return null,
                explanation = explanation,
            )
            // v1 watch_and_pick = v2 recognize
            "recognize", "watch_and_pick" -> {
                val options = o.strings("options")
                val answer = o.str("answer")
                if (options.size < 2 || answer == null || answer !in options) return null
                Exercise.Recognize(o.str("signId") ?: return null, video, options, answer, explanation)
            }
            "choose_sign" -> {
                val options = o.arr("options").mapNotNull { e ->
                    when (e) {
                        is JsonPrimitive -> if (e.isString) SignOption(e.content, "placeholder") else null
                        is JsonObject -> e.str("signId")?.let { SignOption(it, e.str("video") ?: "placeholder") }
                        else -> null
                    }
                }
                val answer = o.str("answer") ?: return null
                if (options.size < 2 || options.none { it.signId == answer }) return null
                Exercise.ChooseSign(o.str("prompt") ?: return null, options, answer, explanation)
            }
            "recall" -> Exercise.Recall(
                signId = o.str("signId") ?: return null,
                video = video,
                prompt = o.str("prompt") ?: return null,
                explanation = explanation,
            )
            // v1 repeat_on_camera = v2 practice (mascotHint = hint)
            "practice", "repeat_on_camera" -> Exercise.Practice(
                signId = o.str("signId") ?: return null,
                video = video,
                hint = o.str("hint") ?: o.str("mascotHint"),
                explanation = explanation,
            )
            "conversation" -> {
                val turns = o.arr("turns").mapNotNull { t -> (t as? JsonObject)?.let(::parseTurn) }
                if (turns.none { it is ConversationTurn.LearnerChoice }) return null
                Exercise.Conversation(o.str("title") ?: "Диалог", turns, explanation)
            }
            else -> null
        }
    }

    private fun parseTurn(o: JsonObject): ConversationTurn? = when (o.str("speaker")) {
        "partner" -> ConversationTurn.Partner(
            signIds = o.strings("signIds"),
            video = o.str("video") ?: "placeholder",
            caption = o.str("caption") ?: "",
        )
        "learner" -> {
            val options = o.strings("options")
            val answer = o.str("answer")
            if (options.size < 2 || answer == null || answer !in options) null
            else ConversationTurn.LearnerChoice(o.str("prompt") ?: "Что ответишь?", options, answer)
        }
        else -> null
    }

    private fun JsonObject.str(key: String): String? =
        (this[key] as? JsonPrimitive)?.takeIf { it.isString }?.content

    private fun JsonObject.bool(key: String): Boolean = (this[key] as? JsonPrimitive)?.booleanOrNull ?: false

    private fun JsonObject.arr(key: String): List<JsonElement> = (this[key] as? JsonArray).orEmpty()

    private fun JsonObject.strings(key: String): List<String> =
        arr(key).mapNotNull { (it as? JsonPrimitive)?.takeIf { p -> p.isString }?.content }
}
