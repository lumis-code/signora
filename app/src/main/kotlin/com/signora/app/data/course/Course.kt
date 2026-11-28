package com.signora.app.data.course

/**
 * Структура обучения: язык → курс → модули → уроки.
 * Один курс = один жестовый язык. Новый язык = новый курс в [CourseCatalog].
 */
data class Course(
    val id: String,
    /** Код языка, как в уроках: "rsl", "kzsl". */
    val language: String,
    val title: String,
    val modules: List<CourseModule>,
)

data class CourseModule(
    val id: String,
    val title: String,
    val description: String,
    /** id уроков по порядку. Урок без файла показываем как «скоро». */
    val lessonIds: List<String>,
)
