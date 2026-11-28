package com.signora.app.data.progress

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

/** Прогресс ученика. */
data class Progress(
    val completedLessonIds: Set<String> = emptySet(),
    /** Очки опыта: начисляем за пройденные упражнения. */
    val xp: Int = 0,
)

/**
 * Где хранится прогресс. Сейчас на телефоне (DataStore).
 * Позже добавим SupabaseProgressRepository для синхронизации между устройствами.
 */
interface ProgressRepository {
    val progress: Flow<Progress>
    suspend fun completeLesson(lessonId: String, earnedXp: Int)
    suspend fun reset()
}

class LocalProgressRepository(private val store: DataStore<Preferences>) : ProgressRepository {
    override val progress: Flow<Progress> = store.data.map { prefs ->
        Progress(
            completedLessonIds = prefs[COMPLETED].orEmpty(),
            xp = prefs[XP] ?: 0,
        )
    }

    override suspend fun completeLesson(lessonId: String, earnedXp: Int) {
        store.edit { prefs ->
            prefs[COMPLETED] = prefs[COMPLETED].orEmpty() + lessonId
            prefs[XP] = (prefs[XP] ?: 0) + earnedXp
        }
    }

    override suspend fun reset() {
        store.edit { it.remove(COMPLETED); it.remove(XP) }
    }

    private companion object {
        val COMPLETED = stringSetPreferencesKey("completed_lessons")
        val XP = intPreferencesKey("xp")
    }
}
