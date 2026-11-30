package com.signora.app.domain.catalog

import com.signora.app.domain.model.Course
import com.signora.app.domain.model.SignLanguage

/**
 * Каталог: какие жестовые языки и курсы есть.
 *
 * Сейчас данные локальные (LocalCourseCatalog: реестр SignLanguages + курсы из assets).
 * Позже сюда подключается серверный каталог — экраны и навигация работают через этот
 * интерфейс и не меняются. Цепочка данных: SignLanguage → Course → Chapter → Level → Lesson.
 */
interface CourseCatalog {
    /** Все жестовые языки, включая «Скоро». Порядок — как показывать. */
    suspend fun signLanguages(): List<SignLanguage>

    /** Курс изучаемого языка (null, если курса ещё нет). */
    suspend fun courseFor(signLanguageId: String): Course?
}
