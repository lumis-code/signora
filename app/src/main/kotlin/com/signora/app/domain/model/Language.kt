package com.signora.app.domain.model

/**
 * Изучаемый ЖЕСТОВЫЙ язык. Каждый — самостоятельный естественный язык: свой словарь,
 * своя грамматика, свой курс. Код НЕ предполагает, что языки устроены одинаково,
 * и не переносит жесты между ними (РЖЯ ≠ КЖЯ ≠ ASL ≠ BSL).
 *
 * [id] — стабильный идентификатор: "rsl", "asl", "bsl". Он хранится в профиле и в уроках
 * и никогда не совпадает с языком интерфейса (AppLocale): РЖЯ можно учить с английским
 * интерфейсом, и наоборот.
 */
data class SignLanguage(
    val id: String,
    val status: Status,
    /** Курс этого языка (null, пока курса нет). */
    val courseId: String?,
    /** На каком языке пишутся значения жестов (глоссы) в курсе: "ru", "en". */
    val glossLanguage: String,
    /** Есть ли ручная азбука (дактиль) и на какой письменности она основана. */
    val fingerspelling: Fingerspelling?,
) {
    enum class Status { AVAILABLE, COMING_SOON }

    val available: Boolean get() = status == Status.AVAILABLE && courseId != null
}

data class Fingerspelling(val script: String, val letters: Int)

/**
 * Локальный каталог жестовых языков. Позже его заменит серверный каталог
 * (см. CourseCatalog), остальной код при этом не меняется.
 */
object SignLanguages {
    const val RSL_ID = "rsl"
    const val ASL_ID = "asl"
    const val BSL_ID = "bsl"

    val RSL = SignLanguage(
        id = RSL_ID,
        status = SignLanguage.Status.AVAILABLE,
        courseId = "rsl",
        glossLanguage = "ru",
        fingerspelling = Fingerspelling(script = "cyrillic-ru", letters = 33),
    )

    /** ASL и BSL — разные языки, у каждого будет свой курс. Курсов пока нет. */
    val ASL = SignLanguage(ASL_ID, SignLanguage.Status.COMING_SOON, courseId = null, glossLanguage = "en", fingerspelling = null)
    val BSL = SignLanguage(BSL_ID, SignLanguage.Status.COMING_SOON, courseId = null, glossLanguage = "en", fingerspelling = null)

    val all: List<SignLanguage> = listOf(RSL, ASL, BSL)

    /** Язык по умолчанию для новых и старых профилей. */
    val DEFAULT: SignLanguage = RSL

    fun byId(id: String?): SignLanguage? = all.firstOrNull { it.id == id }
}
