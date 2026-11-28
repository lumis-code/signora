package com.signora.app

import android.content.Context
import androidx.datastore.preferences.preferencesDataStore
import com.signora.app.data.auth.AuthRepository
import com.signora.app.data.auth.LocalAuthRepository
import com.signora.app.data.lesson.AssetLessonRepository
import com.signora.app.data.lesson.LessonRepository
import com.signora.app.data.progress.LocalProgressRepository
import com.signora.app.data.progress.ProgressRepository

private val Context.dataStore by preferencesDataStore(name = "signora")

/**
 * Все зависимости приложения в одном месте (простая ручная «инъекция»).
 * Чтобы подменить реализацию (например, Supabase вместо локальной), меняем только здесь.
 */
class AppContainer(context: Context) {
    private val store = context.applicationContext.dataStore

    val auth: AuthRepository = LocalAuthRepository(store)
    val progress: ProgressRepository = LocalProgressRepository(store)
    val lessons: LessonRepository = AssetLessonRepository(context.applicationContext.assets)
}
