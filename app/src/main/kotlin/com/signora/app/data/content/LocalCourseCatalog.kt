package com.signora.app.data.content

import com.signora.app.domain.catalog.CourseCatalog
import com.signora.app.domain.model.Course
import com.signora.app.domain.model.SignLanguage
import com.signora.app.domain.model.SignLanguages

/** Каталог из локальных данных: реестр SignLanguages и курсы из assets. Без сервера и базы. */
class LocalCourseCatalog(private val content: ContentRepository) : CourseCatalog {
    override suspend fun signLanguages(): List<SignLanguage> = SignLanguages.all

    override suspend fun courseFor(signLanguageId: String): Course? {
        val language = SignLanguages.byId(signLanguageId)?.takeIf { it.available } ?: return null
        return content.course(language.courseId ?: return null)
    }
}
