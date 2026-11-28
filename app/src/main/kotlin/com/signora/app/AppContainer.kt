package com.signora.app

import android.content.Context
import androidx.datastore.preferences.preferencesDataStore
import com.signora.app.data.auth.AuthRepository
import com.signora.app.data.auth.LocalAuthRepository
import com.signora.app.data.content.AssetContentRepository
import com.signora.app.data.content.ContentRepository
import com.signora.app.data.db.SignoraDatabase
import com.signora.app.data.lesson.AssetLessonRepository
import com.signora.app.data.lesson.LessonRepository
import com.signora.app.data.profile.DataStoreProfileRepository
import com.signora.app.data.profile.ProfileRepository
import com.signora.app.data.progress.AttemptLog
import com.signora.app.data.progress.LocalProgressRepository
import com.signora.app.data.progress.ProgressRepository
import com.signora.app.data.progress.RoomAttemptLog
import com.signora.app.data.reminder.Reminders

private val Context.dataStore by preferencesDataStore(name = "signora")

/**
 * Все зависимости приложения в одном месте (простая ручная «инъекция»).
 * Чтобы подменить реализацию (например, Supabase вместо локальной), меняем только здесь.
 */
class AppContainer(context: Context) {
    private val app = context.applicationContext
    private val store = app.dataStore
    private val db by lazy { SignoraDatabase.create(app) }

    val auth: AuthRepository = LocalAuthRepository(store)
    val profile: ProfileRepository = DataStoreProfileRepository(store)
    val content: ContentRepository = AssetContentRepository(app.assets)
    val attemptLog: AttemptLog by lazy { RoomAttemptLog(db.progressDao(), store) }
    val reminders: Reminders = Reminders(app)

    // Первая версия (уйдут, когда экраны перейдут на content/attemptLog):
    val progress: ProgressRepository = LocalProgressRepository(store)
    val lessons: LessonRepository = AssetLessonRepository(app.assets)
}
