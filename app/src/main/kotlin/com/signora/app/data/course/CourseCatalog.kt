package com.signora.app.data.course

/**
 * Список курсов и модулей. Пока живёт в коде приложения.
 *
 * Важно: здесь только порядок уроков и названия разделов, а не жесты.
 * Уроки, которых ещё нет в content/lessons/, приложение показывает как «скоро».
 * Когда Акбота подготовит план курса, перенесём его в content/ отдельным
 * изменением контракта (нужно согласие Ассема и Алихана).
 */
object CourseCatalog {
    val courses: List<Course> = listOf(
        Course(
            id = "rsl-basics",
            language = "rsl",
            title = "Русский жестовый язык",
            modules = listOf(
                CourseModule(
                    id = "alphabet",
                    title = "Дактиль",
                    description = "Ручная азбука: буквы пальцами",
                    lessonIds = listOf("alphabet-01", "alphabet-02", "alphabet-03"),
                ),
                CourseModule(
                    id = "greetings",
                    title = "Знакомство",
                    description = "Привет, как дела, как тебя зовут",
                    lessonIds = listOf("greetings-01", "greetings-02"),
                ),
            ),
        ),
    )

    fun course(id: String): Course? = courses.firstOrNull { it.id == id }
}
