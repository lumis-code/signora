package com.signora.app.data.content

import com.signora.app.domain.model.ContentStatus
import com.signora.app.domain.model.VocabularyChapter
import com.signora.app.domain.model.VocabularyLevel
import com.signora.app.domain.model.VocabularyWord
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject

/**
 * Читает словарь главы (json-файлы в content/vocabulary). Формат: app/docs/vocabulary.md.
 * Битое слово или вопрос пропускаем, не падаем. Незнакомый статус — DRAFT (безопаснее).
 */
object VocabularyParser {
    private val json = Json { ignoreUnknownKeys = true }

    fun parse(text: String): VocabularyChapter {
        val o = json.parseToJsonElement(text).jsonObject
        val words = o.arr("words").mapNotNull { (it as? JsonObject)?.let(::word) }.distinctBy { it.id }
        val ids = words.map { it.id }.toSet()
        return VocabularyChapter(
            id = o.str("id") ?: error("нет id словаря"),
            language = o.str("language") ?: "rsl",
            title = o.str("title") ?: "",
            version = (o["version"] as? JsonPrimitive)?.intOrNull ?: 1,
            words = words,
            levels = o.arr("levels").mapNotNull { l ->
                val lo = l as? JsonObject ?: return@mapNotNull null
                VocabularyLevel(
                    id = lo.str("id") ?: return@mapNotNull null,
                    title = lo.str("title") ?: "",
                    // Ссылки на несуществующие слова пропускаем.
                    wordIds = lo.strings("words").filter { it in ids },
                    review = (lo["review"] as? JsonPrimitive)?.booleanOrNull == true,
                )
            },
        )
    }

    private fun word(o: JsonObject): VocabularyWord? {
        val id = o.str("id") ?: return null
        val word = o.str("word") ?: return null
        val meaning = o.str("meaning") ?: return null
        val gesture = o.obj("gesture")
        val media = o.obj("media")
        val recognition = o.obj("recognition")
        return VocabularyWord(
            id = id,
            word = word,
            translation = o.str("translation"),
            category = o.str("category") ?: "",
            meaning = meaning,
            example = o.str("example"),
            explanation = o.str("explanation"),
            status = o.str("status")?.let { s -> ContentStatus.entries.firstOrNull { it.name == s } } ?: ContentStatus.DRAFT,
            author = o.str("author"),
            source = o.str("source"),
            gesture = VocabularyWord.Gesture(
                signId = gesture?.str("signId"),
                explanation = gesture?.str("explanation"),
                validated = (gesture?.get("validated") as? JsonPrimitive)?.booleanOrNull == true,
                validatedBy = gesture?.str("validatedBy"),
            ),
            media = VocabularyWord.Media(video = media?.str("video"), poster = media?.str("poster"), source = media?.str("source")),
            recognition = VocabularyWord.Recognition(classId = recognition?.str("classId")),
            materials = o.arr("materials").mapNotNull { m ->
                val mo = m as? JsonObject ?: return@mapNotNull null
                VocabularyWord.Material(mo.str("type") ?: "note", mo.str("title") ?: return@mapNotNull null, mo.str("ref"))
            },
        )
    }

    private fun JsonObject.str(key: String): String? =
        (this[key] as? JsonPrimitive)?.takeIf { it !is JsonNull && it.isString }?.content?.takeIf { it.isNotBlank() }

    private fun JsonObject.obj(key: String): JsonObject? = this[key] as? JsonObject
    private fun JsonObject.arr(key: String): List<JsonElement> = (this[key] as? JsonArray).orEmpty()
    private fun JsonObject.strings(key: String): List<String> =
        arr(key).mapNotNull { (it as? JsonPrimitive)?.takeIf { p -> p.isString }?.content }
}
