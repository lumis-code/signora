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
 * онбординг → план → главная → уровень «Буквы А, Б, В» → один урок на три буквы:
 * знакомство → различение (с ошибкой) → камера → повторение (ошибка исправлена) → итог → уровень пройден.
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

            // Главная → страница уровня 1 «Буквы А, Б, В»: один урок на три буквы.
            waitFor("Продолжить")
            click("Продолжить")
            waitFor("Буквы А, Б, В")
            waitFor("Один урок на все буквы уровня", substring = true)
            waitFor("Заданий")
            click("Начать")

            // Этап 1: знакомство со всеми тремя буквами, можно листать назад.
            waitFor("Этап 1 из 5 · Знакомимся с буквами")
            waitFor("Буква 1 из 3")
            click("Следующая буква")
            waitFor("Буква 2 из 3")
            // Видео ещё нет — заглушка, урок от этого не блокируется.
            waitFor("Обучающее видео скоро появится")
            click("Назад")
            waitFor("Буква 1 из 3")
            click("Следующая буква")
            click("Следующая буква")
            waitFor("Буква 3 из 3")
            click("К упражнениям")

            // Этап 2: различаем буквы; честно сказано, что материал только для А. Ошибаемся.
            waitFor("Этап 2 из 5 · Различаем буквы")
            waitFor("Вопросы по видео пока только для: А", substring = true)
            waitFor("Что означает этот жест?")
            click("Б")
            waitFor("Пока неверно")
            waitFor("Правильный ответ: А")
            waitFor("Этот вопрос вернётся чуть позже.")
            click("Продолжить")

            // Этап 3: камера с проверкой ИИ для каждой буквы (у эмулятора нет руки в кадре —
            // пропускаем честно, без «верно»).
            waitFor("Этап 3 из 5 · Показываем перед камерой")
            for (letter in listOf("А", "Б", "В")) {
                waitFor("Покажи букву $letter")
                waitFor("Я готов")
                click("Не могу сейчас")
                waitFor("Пропустили")
                click("Продолжить")
            }

            // Этап 4: повторение; вопрос с ошибкой вернулся — теперь верно.
            waitFor("Этап 4 из 5 · Повторяем вперемешку")
            waitFor("Исправляем ошибки")
            click("А")
            waitFor("Верно!")
            click("Продолжить")

            // Этап 5: итог со статистикой.
            waitFor("Уровень 1 пройден!")
            waitFor("Итоги урока")
            waitFor("Верно с первого раза")
            waitFor("0 из 1")
            waitFor("Ошибок исправлено")
            waitFor("Повторить ошибки")
            click("Продолжить")

            // Первый раз прошли «А, Б, В» — открылась глава 2 (ТЗ «Глава 2», раздел 7).
            waitFor("Новая глава открыта!")
            waitFor("Через 2 минуты ты сможешь так же")
            waitFor("Бонус x2 XP")
            waitFor("Выучить первое слово")
            click("Продолжить буквы")
            waitFor("Пройден")
            waitFor("Пройти ещё раз")
        }
        // Урок уровня записан одним прохождением; пропуск камеры — не тренировка и не проверка ИИ.
        val app = InstrumentationRegistry.getInstrumentation().targetContext.applicationContext as SignoraApp
        val summary = runBlocking { app.container.attemptLog.summary("rsl").first() }
        assertTrue("alphabet-01" in summary.completedLessonIds)
        assertTrue(summary.practisedSignIds.isEmpty())
        assertTrue(summary.aiVerifiedSignIds.isEmpty())
    }
}
