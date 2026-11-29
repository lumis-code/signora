package com.signora.app

import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import kotlinx.coroutines.runBlocking

/**
 * Главный путь ученика на настоящем устройстве или эмуляторе:
 * онбординг → план → главная → уровень «Буква А» → урок с ошибкой → повтор → итог → уровень пройден.
 *
 * Запуск: .\gradlew.bat connectedDebugAndroidTest (нужен запущенный эмулятор или телефон).
 * Тест сбрасывает профиль и прогресс приложения на устройстве перед запуском.
 */
@OptIn(ExperimentalTestApi::class)
@RunWith(AndroidJUnit4::class)
class MainPathTest {
    @get:Rule
    val compose = createEmptyComposeRule()

    @Before
    fun freshStart() {
        val app = InstrumentationRegistry.getInstrumentation().targetContext.applicationContext as SignoraApp
        runBlocking { app.container.resetAll() }
        // Тексты проверяем на русском: язык интерфейса задаём явно, а не по языку эмулятора.
        app.container.appLocale.preset(com.signora.app.domain.locale.AppLocale.RU)
    }

    private fun waitFor(text: String) = compose.waitUntilAtLeastOneExists(hasText(text), timeoutMillis = 10_000)

    private fun click(text: String) {
        waitFor(text)
        val node = compose.onNodeWithText(text)
        runCatching { node.performScrollTo() } // кнопка может быть вне прокручиваемого списка
        node.performClick()
        compose.waitForIdle()
    }

    @Test
    fun onboardingThenLessonWithMistakeThenHome() {
        ActivityScenario.launch(MainActivity::class.java).use {
            // Первый запуск: Welcome → язык приложения (русский) → изучаемый язык (РЖЯ) → обычные шаги.
            click("Начать")
            waitFor("Выбери язык приложения")
            click("Русский")
            click("Дальше")
            waitFor("Какой жестовый язык хочешь учить?")
            waitFor("Американский жестовый язык (ASL)")
            click("Дальше")
            // Пропускаем цель, новичок (без теста уровня), дневная цель по умолчанию, без напоминаний.
            click("Пропустить")
            click("Полный новичок")
            click("Дальше")
            click("Дальше")
            click("Дальше")
            waitFor("Твой план")
            waitFor("Первый урок: Буква А")
            click("Начать обучение")

            // Главная → страница уровня «Буква А» (настоящий урок Акботы).
            waitFor("Продолжить")
            click("Продолжить")
            waitFor("Буква А")
            waitFor("Заданий")
            click("Начать")

            // Задание 1 (узнай жест): ошибаемся.
            waitFor("Что означает этот жест?")
            click("Б")
            waitFor("Пока неверно")
            waitFor("Правильный ответ: А")
            click("Продолжить")

            // Задание 2 (камера): ИИ-проверка не подключена, честно пропускаем.
            waitFor("ИИ-проверка жестов пока не подключена")
            click("Не могу сейчас")
            waitFor("Пропустили")
            click("Продолжить")

            // Второй круг: исправляем ошибку.
            waitFor("Исправляем ошибки")
            click("А")
            waitFor("Верно!")
            click("Продолжить")

            // Итог и возврат на страницу уровня: уровень отмечен пройденным.
            waitFor("Уровень пройден!")
            waitFor("Повторить ошибки")
            click("Продолжить")
            waitFor("Пройден")
            waitFor("Пройти ещё раз")
        }
    }
}
