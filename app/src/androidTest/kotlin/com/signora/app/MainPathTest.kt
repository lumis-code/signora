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
 * онбординг → план → главная → урок с ошибкой → повтор ошибки → итог → главная.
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
            // Онбординг: пропускаем цель, новичок (без теста уровня), дневная цель по умолчанию, без напоминаний.
            click("Начать")
            click("Пропустить")
            click("Полный новичок")
            click("Дальше")
            click("Дальше")
            click("Дальше")
            waitFor("Твой план")
            waitFor("Первый урок: Буква А")
            click("Начать обучение")

            // Главная: следующий урок — настоящий урок Акботы alphabet-01.
            waitFor("Следующий урок")
            click("Продолжить")

            // Задание 1 (узнай жест): ошибаемся.
            waitFor("Что означает этот жест?")
            click("Б")
            waitFor("Пока неверно")
            waitFor("Правильный ответ: А")
            click("Продолжить")

            // Задание 2 (камера): пропускаем.
            click("Не могу сейчас")
            waitFor("Пропустили")
            click("Продолжить")

            // Второй круг: исправляем ошибку.
            waitFor("Исправляем ошибки")
            click("А")
            waitFor("Верно!")
            click("Продолжить")

            // Итог.
            waitFor("Урок пройден!")
            waitFor("Повторить ошибки")
            click("К урокам")

            // Главная: урок А пройден, следующий — Б, В, Г, Д.
            compose.waitUntilAtLeastOneExists(hasContentDescription("Буква А, пройден"), timeoutMillis = 10_000)
            compose.waitUntilAtLeastOneExists(hasContentDescription("Буквы Б, В, Г, Д, следующий"), timeoutMillis = 10_000)
        }
    }
}
