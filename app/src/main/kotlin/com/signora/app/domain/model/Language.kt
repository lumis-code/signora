package com.signora.app.domain.model

/**
 * Описание жестового языка. Каждый язык самостоятельный: свой словарь, свой курс,
 * своя грамматика. Код НЕ предполагает, что языки устроены одинаково.
 * РЖЯ и КЖЯ — разные языки, жесты между ними не переносятся.
 */
data class LanguageProfile(
    /** Код, как в уроках и content/signs.csv: "rsl", "kzsl". */
    val code: String,
    val name: String,
    /** На каком языке пишутся значения жестов (глоссы): "ru", "kk". */
    val glossLanguage: String,
    /** Есть ли ручная азбука (дактиль) и на какой письменности она основана. */
    val fingerspelling: Fingerspelling?,
)

data class Fingerspelling(val script: String, val letters: Int)

/** Реестр языков приложения. Новый язык = новая запись + свой курс. */
object Languages {
    val RSL = LanguageProfile(
        code = "rsl",
        name = "Русский жестовый язык",
        glossLanguage = "ru",
        fingerspelling = Fingerspelling(script = "cyrillic-ru", letters = 33),
    )

    val all: List<LanguageProfile> = listOf(RSL)

    fun byCode(code: String): LanguageProfile? = all.firstOrNull { it.code == code }
}
