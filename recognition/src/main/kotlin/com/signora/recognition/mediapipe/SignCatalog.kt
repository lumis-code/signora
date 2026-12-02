package com.signora.recognition.mediapipe

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/** labels.json рядом с моделью (его пишет ml/train/train.py). */
@Serializable
data class ModelLabels(
    val format_version: Int,
    val feature_dim: Int,
    val frames: Int,
    val resample: String,
    val classes: List<String>,
    val no_event: String? = null,
    val threshold: Float,
    /** Модель обучена работать без плеч в кадре (камера близко). У старых моделей поля нет. */
    val pose_optional: Boolean = false,
    /**
     * Свой порог для отдельных классов, по имени класса. Например, Щ модель часто принимает
     * за Ш, и с общим порогом правильную Щ почти не засчитывали. У старых моделей поля нет.
     */
    val class_thresholds: Map<String, Float> = emptyMap(),
) {
    /** Порог для класса: свой, если задан, иначе общий. */
    fun thresholdFor(index: Int): Float = classes.getOrNull(index)?.let { class_thresholds[it] } ?: threshold

    companion object {
        private val json = Json { ignoreUnknownKeys = true }

        fun parse(text: String): ModelLabels = json.decodeFromString(serializer(), text).also {
            require(it.format_version == FeatureFormat.VERSION) { "модель для формата v${it.format_version}, а код для v${FeatureFormat.VERSION}" }
            require(it.feature_dim == FeatureFormat.DIM) { "модель ждёт ${it.feature_dim} признаков" }
            require(it.resample == "nearest") { "неизвестный способ приведения длины: ${it.resample}" }
        }
    }
}

/**
 * Связь signId (из content/signs.csv) с классом модели.
 * Класс ищем по gloss_ru: у буквы А gloss_ru = "А", и модель тоже называет класс "А".
 * Язык должен совпадать с языком модели (сейчас только rsl).
 */
class SignCatalog(private val glossBySign: Map<String, Pair<String, String>>) {

    /** Индекс класса модели для signId или null, если модель этот жест не знает. */
    fun classIndex(signId: String, labels: ModelLabels, modelLanguage: String = "rsl"): Int? {
        val (language, gloss) = glossBySign[signId] ?: return null
        if (language != modelLanguage) return null
        return labels.classes.indexOf(gloss).takeIf { it >= 0 && gloss != labels.no_event }
    }

    companion object {
        /** Разбор signs.csv: signId,language,gloss_ru,... (поддерживает кавычки). */
        fun parseCsv(text: String): SignCatalog {
            val rows = text.lineSequence().filter { it.isNotBlank() }.map(::splitCsvLine).toList()
            if (rows.isEmpty()) return SignCatalog(emptyMap())
            val header = rows.first()
            val id = header.indexOf("signId")
            val lang = header.indexOf("language")
            val gloss = header.indexOf("gloss_ru")
            require(id >= 0 && lang >= 0 && gloss >= 0) { "в signs.csv нет колонок signId, language, gloss_ru" }
            return SignCatalog(rows.drop(1).filter { it.size > maxOf(id, lang, gloss) }
                .associate { it[id] to (it[lang] to it[gloss]) })
        }

        private fun splitCsvLine(line: String): List<String> {
            val out = mutableListOf<String>()
            val cur = StringBuilder()
            var quoted = false
            var i = 0
            while (i < line.length) {
                val c = line[i]
                when {
                    c == '"' && quoted && i + 1 < line.length && line[i + 1] == '"' -> { cur.append('"'); i++ }
                    c == '"' -> quoted = !quoted
                    c == ',' && !quoted -> { out.add(cur.toString().trim()); cur.clear() }
                    else -> cur.append(c)
                }
                i++
            }
            out.add(cur.toString().trim().trimEnd('\r'))
            return out
        }
    }
}
