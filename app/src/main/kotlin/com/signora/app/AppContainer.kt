package com.signora.app

import androidx.room.withTransaction
import com.signora.app.data.achievements.AchievementRepository
import com.signora.app.data.settings.AppLocaleStore
import com.signora.app.data.content.LocalCourseCatalog
import com.signora.app.domain.catalog.CourseCatalog
import android.content.Context
import androidx.datastore.preferences.preferencesDataStore
import com.signora.app.data.auth.AuthRepository
import com.signora.app.data.auth.LocalAuthRepository
import com.signora.app.data.content.AssetContentRepository
import com.signora.app.data.content.ContentRepository
import com.signora.app.data.db.SignoraDatabase
import com.signora.app.data.economy.EconomyRepository
import com.signora.app.data.profile.DataStoreProfileRepository
import com.signora.app.data.profile.ProfileRepository
import com.signora.app.data.progress.AttemptLog
import com.signora.app.data.progress.RoomAttemptLog
import com.signora.app.data.reminder.Reminders
import com.signora.app.data.settings.DataStoreSettingsRepository
import com.signora.app.data.settings.SettingsRepository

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
    /** Жесты, которые реально проверяет распознаватель (читается один раз, в фоне). */
    val recognitionCoverage: Map<String, String> by lazy { com.signora.app.recognition.RecognizerProvider.coverage(app) }
    val content: ContentRepository = AssetContentRepository(app.assets, recognizable = { recognitionCoverage.keys })
    /** Каталог жестовых языков и курсов. Сейчас локальный; серверный подключается здесь. */
    val catalog: CourseCatalog = LocalCourseCatalog(content)
    /** Язык интерфейса (не путать с изучаемым жестовым языком в профиле). */
    val appLocale: AppLocaleStore = AppLocaleStore(app)
    /** Магазин, инвентарь, заморозки серии. Баланс XP считается из того же журнала уроков. */
    // walletState сразу начинает читать кошелёк, чтобы экраны не мигали «0 XP».
    val economy: EconomyRepository by lazy { EconomyRepository(db).also { it.walletState } }
    /** Достижения: считаются из того же журнала, награда — XP в общий баланс. */
    val achievements: AchievementRepository by lazy { AchievementRepository(db, content, catalog, profile) }
    private val roomLog by lazy { RoomAttemptLog(
            db.progressDao(), store, frozenDays = economy.frozenDays,
            inTransaction = { block -> db.withTransaction { block() } },
        ) }
    val attemptLog: AttemptLog get() = roomLog
    val reminders: Reminders = Reminders(app)
    val settings: SettingsRepository = DataStoreSettingsRepository(store)
    val versionName: String = runCatching { app.packageManager.getPackageInfo(app.packageName, 0).versionName }.getOrNull() ?: "?"

    /** Сбросить профиль, вход и весь прогресс (для «Начать заново» и для тестов). */
    suspend fun resetAll() {
        profile.update { com.signora.app.domain.profile.UserProfile() }
        auth.signOut()
        kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { db.clearAllTables() }
        reminders.schedule(null)
    }

    /** Один раз при запуске: перенести XP и уроки из первой версии приложения в журнал. */
    suspend fun migrate() = roomLog.migrateLegacy()
}
