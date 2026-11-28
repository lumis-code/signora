package com.signora.app.data.profile

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import com.signora.app.domain.profile.UserProfile
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.serialization.json.Json

/** Профиль ученика. Сейчас на телефоне (DataStore), позже синхронизация с Supabase. */
interface ProfileRepository {
    val profile: Flow<UserProfile>
    suspend fun update(change: (UserProfile) -> UserProfile)
}

class DataStoreProfileRepository(private val store: DataStore<Preferences>) : ProfileRepository {
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

    override val profile: Flow<UserProfile> = store.data.map { prefs ->
        prefs[KEY]?.let { runCatching { json.decodeFromString(UserProfile.serializer(), it) }.getOrNull() }
            ?: UserProfile()
    }

    override suspend fun update(change: (UserProfile) -> UserProfile) {
        val next = change(profile.first())
        store.edit { it[KEY] = json.encodeToString(UserProfile.serializer(), next) }
    }

    private companion object {
        val KEY = stringPreferencesKey("profile_json")
    }
}
