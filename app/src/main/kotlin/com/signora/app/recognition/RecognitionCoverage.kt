package com.signora.app.recognition

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/**
 * Какие жесты распознаватель РЕАЛЬНО умеет проверять.
 *
 * Распознаватель Алихана связывает signId с классом модели так: строка signId в
 * content/signs.csv (зона Акботы) → gloss_ru (например «Б») → класс модели с тем же именем
 * (models/<модель>.labels.json). Если связи нет, распознаватель не отказывает, а ведёт себя как
 * заглушка (засчитывает жест через 30 кадров). Поэтому приложение включает проверку ИИ
 * только для жестов из этого множества: иначе ученик увидел бы «верно» без настоящей проверки.
 *
 * Считается так же, как в recognition/SignCatalog. Чистая функция — проверяется тестами.
 */
object RecognitionCoverage {
    /**
     * [signsCsv] — текст signs.csv; [labelsJson] — текст labels.json модели; [language] — язык модели.
     * Возвращает signId → имя класса модели.
     */
    fun compute(signsCsv: String, labelsJson: String, language: String = "rsl"): Map<String, String> {
        val labels = runCatching { Json.parseToJsonElement(labelsJson).jsonObject }.getOrNull() ?: return emptyMap()
        val classes = labels.strings("classes").toSet()
        val noEvent = labels["no_event"]?.jsonPrimitive?.content
        val rows = signsCsv.lineSequence().filter { it.isNotBlank() }.map(::split).toList()
        if (rows.isEmpty()) return emptyMap()
        val header = rows.first()
        val id = header.indexOf("signId")
        val lang = header.indexOf("language")
        val gloss = header.indexOf("gloss_ru")
        if (id < 0 || lang < 0 || gloss < 0) return emptyMap()
        return rows.drop(1)
            .filter { it.size > maxOf(id, lang, gloss) }
            .filter { it[lang] == language && it[gloss] in classes && it[gloss] != noEvent }
            .associate { it[id] to it[gloss] }
    }

    /**
     * Покрытие нескольких моделей ([labelsJsons] в порядке проверки, как в распознавателе):
     * если класс есть у двух моделей, жест проверяет первая.
     */
    fun computeAll(signsCsv: String, labelsJsons: List<String>, language: String = "rsl"): Map<String, String> =
        labelsJsons.fold(emptyMap()) { known, labels -> compute(signsCsv, labels, language) + known }

    private fun JsonObject.strings(key: String): List<String> =
        runCatching { this[key]!!.jsonArray.map { it.jsonPrimitive.content } }.getOrDefault(emptyList())

    /** Простая строка CSV с кавычками (как в recognition/SignCatalog). */
    private fun split(line: String): List<String> {
        val out = mutableListOf<String>()
        val cur = StringBuilder()
        var quoted = false
        var i = 0
        while (i < line.length) {
            val c = line[i]
            when {
                c == '"' && quoted && i + 1 < line.length && line[i + 1] == '"' -> { cur.append('"'); i++ }
                c == '"' -> quoted = !quoted
                c == ',' && !quoted -> { out += cur.toString().trim(); cur.clear() }
                else -> cur.append(c)
            }
            i++
        }
        out += cur.toString().trim()
        return out
    }
}
