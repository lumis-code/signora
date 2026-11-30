package com.signora.app

import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.performScrollTo
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import kotlinx.coroutines.flow.first
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import kotlinx.coroutines.runBlocking

/**
 * Главный путь ученика на настоящем устройстве или эмуляторе:
 * онбординг → план → главная → уровень «Буквы А, Б, В» → урок «А» с ошибкой → повтор → итог «Буква А»
 * → уровень 1 из 3 → урок «Б» (по шаблону) → урок «В» (открыт касанием буквы) → уровень пройден.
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
        // Камера разрешена, как у ученика, который уже нажал «Разрешить»: экран практики её запускает.
        InstrumentationRegistry.getInstrumentation().uiAutomation
            .grantRuntimePermission(app.packageName, android.Manifest.permission.CAMERA)
        // Тексты проверяем на русском: язык интерфейса задаём явно, а не по языку эмулятора.
        app.container.appLocale.preset(com.signora.app.domain.locale.AppLocale.RU)
    }

    private fun waitFor(text: String, substring: Boolean = false) = compose.waitUntilAtLeastOneExists(hasText(text, substring = substring), timeoutMillis = 10_000)

    private fun click(text: String) {
        waitFor(text)
        // Онбординг игнорирует второе нажатие «Дальше» быстрее 200 мс (защита от двойного касания).
        // Человек так быстро не нажимает, а тест — может: делаем паузу как у человека.
        Thread.sleep(250)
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
            waitFor("Первый урок: Буквы А, Б, В")
            click("Начать обучение")

            // Главная → страница уровня 1 «Буквы А, Б, В» (настоящий урок Акботы: пока материал только для А).
            waitFor("Продолжить")
            click("Продолжить")
            waitFor("Буквы А, Б, В")
            waitFor("Для некоторых букв учебный материал ещё готовится", substring = true)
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

            // Итог буквы и возврат на страницу уровня: пройдена 1 буква из 3, уровень ещё не пройден.
            waitFor("Буква А пройдена!")
            waitFor("Повторить ошибки")
            click("Продолжить")
            waitFor("1 из 3")
            assertEquals(0, compose.onAllNodes(hasText("Пройти ещё раз")).fetchSemanticsNodes().size)

            // Буква Б: урок по шаблону (жест заглушкой), тот же ход — знакомство, вопрос, камера.
            click("Продолжить: Б")
            waitFor("Материал для этой буквы ещё готовится", substring = true)
            click("Понятно")
            waitFor("Что означает этот жест?")
            click("Б")
            waitFor("Верно!")
            click("Продолжить")
            waitFor("ИИ-проверка жестов пока не подключена")
            // Камера включается на эмуляторе не мгновенно: ждём, пока кнопка станет доступна.
            compose.waitUntil(15_000) { runCatching { compose.onNodeWithText("Я потренировался").assertIsEnabled() }.isSuccess }
            click("Я потренировался")
            waitFor("Тренировка засчитана")
            click("Продолжить")
            waitFor("Буква Б пройдена!")
            click("Продолжить")
            waitFor("2 из 3")

            // Букву В открываем касанием по самой букве.
            compose.waitUntilAtLeastOneExists(hasContentDescription("Буква В:", substring = true), 10_000)
            compose.onNode(hasContentDescription("Буква В:", substring = true)).performClick()
            compose.waitForIdle()
            click("Понятно")
            waitFor("Что означает этот жест?")
            click("В")
            waitFor("Верно!")
            click("Продолжить")
            compose.waitUntil(15_000) { runCatching { compose.onNodeWithText("Я потренировался").assertIsEnabled() }.isSuccess }
            click("Я потренировался")
            click("Продолжить")
            waitFor("Буква В пройдена!")
            click("Продолжить")

            // Все три буквы пройдены — уровень пройден.
            waitFor("3 из 3")
            waitFor("Пройден")
            waitFor("Пройти ещё раз")
        }
        // Каждая буква записана отдельным уроком.
        val app = InstrumentationRegistry.getInstrumentation().targetContext.applicationContext as SignoraApp
        val done = runBlocking { app.container.attemptLog.summary("rsl").first().completedLessonIds }
        assertTrue(done.containsAll(setOf("alphabet-01", "alphabet-letter_b", "alphabet-letter_v")))
    }
}
