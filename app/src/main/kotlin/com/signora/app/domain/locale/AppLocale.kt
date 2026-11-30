package com.signora.app.domain.locale

/**
 * Язык ИНТЕРФЕЙСА приложения (кнопки, подсказки, меню).
 * Это не изучаемый жестовый язык (см. SignLanguage): одно не меняет другое.
 *
 * Новый язык интерфейса = запись здесь + папка res/values-<tag>/strings.xml,
 * переведённая полностью и проверенная. Пока перевод не готов — [ready] = false,
 * и язык нигде не показывается.
 */
enum class AppLocale(val tag: String, /** Название на самом этом языке — не переводится. */ val nativeName: String, val ready: Boolean) {
    RU("ru", "Русский", ready = true),
    EN("en", "English", ready = true),
    ;

    companion object {
        /** Языки, которые можно выбрать. */
        val supported: List<AppLocale> get() = entries.filter { it.ready }

        /** Если язык телефона не поддерживается. */
        val FALLBACK: AppLocale = EN

        fun byTag(tag: String?): AppLocale? = tag?.let { t ->
            val lang = t.substringBefore('-').substringBefore('_').lowercase()
            supported.firstOrNull { it.tag == lang }
        }

        /**
         * Первый запуск: первый поддерживаемый язык из языков телефона (по порядку предпочтения),
         * иначе [FALLBACK]. Тем, кто уже учился до обновления, оставляем русский:
         * раньше интерфейс был только на нём, и он не должен смениться сам.
         */
        fun resolveFirstRun(systemTags: List<String>, existingUser: Boolean): AppLocale =
            if (existingUser) RU
            else systemTags.firstNotNullOfOrNull { byTag(it) } ?: FALLBACK
    }
}
