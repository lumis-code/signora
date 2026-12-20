package com.signora.app.data.profile

import android.util.Log
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import com.signora.app.domain.profile.UserProfile
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.serialization.json.Json

/** Профиль ученика. Сейчас на телефоне (DataStore), позже синхронизация с Supabase. */
interface ProfileRepository {
    val profile: Flow<UserProfile>
    suspend fun update(change: (UserProfile) -> UserProfile)
}

class DataStoreProfileRepository(
    private val store: DataStore<Preferences>,
    /** Куда писать сбой разбора профиля (в тестах — подмена: android.util.Log на JVM нет). */
    private val logError: (String, Throwable) -> Unit = { message, e -> Log.e(TAG, message, e) },
) : ProfileRepository {
    // coerceInputValues: незнакомое значение (например, цель из новой версии) → значение по умолчанию,
    // а не сбой разбора всего профиля.
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true; coerceInputValues = true }

    override val profile: Flow<UserProfile> = store.data.map { prefs -> prefs[KEY]?.let(::decode) ?: UserProfile() }

    /**
     * Чтение и запись в одной транзакции DataStore: два быстрых изменения подряд не теряют друг друга.
     * Если сохранённый профиль не разобрать, его текст не пропадает: он остаётся копией в [BROKEN_KEY]
     * (первая испорченная версия), сбой пишется в лог, а изменение применяется к профилю по умолчанию.
     */
    override suspend fun update(change: (UserProfile) -> UserProfile) {
        store.edit { prefs ->
            val raw = prefs[KEY]
            val current = raw?.let(::decode) ?: run {
                if (raw != null && prefs[BROKEN_KEY] == null) prefs[BROKEN_KEY] = raw
                UserProfile()
            }
            prefs[KEY] = json.encodeToString(UserProfile.serializer(), change(current))
        }
    }

    private fun decode(raw: String): UserProfile? =
        runCatching { json.decodeFromString(UserProfile.serializer(), raw) }
            .onFailure { logError("профиль не разобран, сохранённый текст не стираем", it) }
            .getOrNull()

    private companion object {
        const val TAG = "ProfileRepository"
        val KEY = stringPreferencesKey("profile_json")
        /** Копия профиля, который не удалось разобрать (чтобы его можно было восстановить). */
        val BROKEN_KEY = stringPreferencesKey("profile_json_broken")
    }
}
