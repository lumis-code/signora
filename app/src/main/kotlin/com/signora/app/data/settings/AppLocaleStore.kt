package com.signora.app.data.settings

import android.content.res.Resources
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.MutableStateFlow
import android.app.LocaleManager
import android.content.Context
import android.content.res.Configuration
import android.os.Build
import android.os.LocaleList
import com.signora.app.domain.locale.AppLocale
import java.util.Locale

/**
 * Хранит и применяет язык интерфейса. Без сторонних библиотек:
 * - Android 13+: системный выбор языка приложения (LocaleManager) — виден и в настройках телефона;
 * - Android 8–12: сохраняем сами и подменяем язык при создании экрана ([wrap]).
 *
 * Хранится в SharedPreferences, потому что язык нужен синхронно, до первого кадра.
 */
class AppLocaleStore(context: Context) {
    private val app = context.applicationContext
    private val prefs = app.getSharedPreferences("app_locale", Context.MODE_PRIVATE)

    /** Сохранённый язык или null (ещё не выбран — первый запуск после установки или обновления). */
    fun saved(): AppLocale? = AppLocale.byTag(prefs.getString(KEY, null))

    /** Текущий язык интерфейса (для отображения в настройках). На Android 13+ его могли сменить в настройках телефона. */
    fun current(): AppLocale {
        if (Build.VERSION.SDK_INT >= 33) {
            val sys = app.getSystemService(LocaleManager::class.java).applicationLocales
            if (!sys.isEmpty) AppLocale.byTag(sys[0].toLanguageTag())?.let { return it }
        }
        return saved() ?: AppLocale.resolveFirstRun(systemTags(), existingUser = false)
    }

    /**
     * Языки телефона по порядку предпочтения. Берём из системной конфигурации:
     * LocaleList.getDefault() после выбора языка приложения возвращает уже его.
     */
    fun systemTags(): List<String> {
        val list = if (Build.VERSION.SDK_INT >= 33) app.getSystemService(LocaleManager::class.java).systemLocales
        else Resources.getSystem().configuration.locales
        return (0 until list.size()).map { list[it].toLanguageTag() }
    }

    /**
     * Первый запуск: выбрать язык один раз. [existingUser] — ученик уже прошёл онбординг
     * до этого обновления: ему оставляем русский, как было.
     */
    fun initOnce(existingUser: Boolean) {
        if (saved() != null) return
        val locale = if (Build.VERSION.SDK_INT >= 33) {
            // Язык мог быть уже выбран в настройках телефона для этого приложения.
            val sys = app.getSystemService(LocaleManager::class.java).applicationLocales
            AppLocale.byTag(if (sys.isEmpty) null else sys[0].toLanguageTag())
                ?: AppLocale.resolveFirstRun(systemTags(), existingUser)
        } else {
            AppLocale.resolveFirstRun(systemTags(), existingUser)
        }
        persist(locale)
        if (Build.VERSION.SDK_INT >= 33) applySystem(locale)
        _locale.value = locale
    }

    private val _locale = MutableStateFlow(current())

    /**
     * Текущий язык интерфейса. Экраны берут тексты по нему (ProvideAppLocale), поэтому
     * смена языка не пересоздаёт экран: состояние, шаг онбординга и прогресс сохраняются.
     */
    val locale: StateFlow<AppLocale> = _locale

    /** Сменить язык интерфейса. Изучаемый жестовый язык не меняется. */
    fun set(locale: AppLocale) {
        if (_locale.value == locale && saved() == locale) return
        persist(locale)
        // Android 13+: системный выбор языка приложения (виден в настройках телефона).
        // Экран при этом не пересоздаётся: MainActivity обрабатывает смену языка сама.
        applySystem(locale)
        _locale.value = locale
    }

    /** Язык мог измениться в настройках телефона, пока приложение было в фоне. */
    fun refresh() {
        val now = current()
        if (now != _locale.value) {
            persist(now)
            _locale.value = now
        }
    }

    /** Задать язык без экрана (тесты, служебные сценарии). Экран подхватит его при следующем создании. */
    fun preset(locale: AppLocale) {
        persist(locale)
        applySystem(locale)
        _locale.value = locale
    }

    /**
     * Подставить сохранённый язык в контекст экрана. Нужно на Android 8–12, а на 13+ —
     * только в самый первый запуск после обновления: система применяет новый язык
     * не сразу, и первый экран иначе открылся бы на языке телефона.
     */
    fun wrap(base: Context): Context {
        if (Build.VERSION.SDK_INT >= 33) {
            // Язык могли сменить в настройках телефона: он главнее, запоминаем его.
            val sys = app.getSystemService(LocaleManager::class.java).applicationLocales
            if (!sys.isEmpty) AppLocale.byTag(sys[0].toLanguageTag())?.let { if (it != saved()) persist(it) }
        }
        val locale = saved() ?: return base
        val shown = base.resources.configuration.locales[0]?.language
        if (shown == locale.tag) return base
        val l = Locale.forLanguageTag(locale.tag)
        Locale.setDefault(l)
        val config = Configuration(base.resources.configuration).apply { setLocales(LocaleList(l)) }
        return base.createConfigurationContext(config)
    }

    private fun persist(locale: AppLocale) {
        prefs.edit().putString(KEY, locale.tag).apply()
    }

    private fun applySystem(locale: AppLocale) {
        if (Build.VERSION.SDK_INT < 33) return
        app.getSystemService(LocaleManager::class.java).applicationLocales = LocaleList.forLanguageTags(locale.tag)
    }

    private companion object {
        const val KEY = "tag"
    }
}
