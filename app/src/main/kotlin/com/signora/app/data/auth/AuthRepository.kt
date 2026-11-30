package com.signora.app.data.auth

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

data class User(val name: String, val email: String)

/** Состояние сессии для навигации. */
data class SessionState(
    val onboardingDone: Boolean = false,
    val user: User? = null,
)

/**
 * Вход и регистрация. Сейчас ЗАГЛУШКА: ничего не отправляет в сеть и не хранит
 * пароль, просто запоминает имя и email на телефоне.
 * Позже заменим на SupabaseAuthRepository (бесплатный тариф), экраны не изменятся.
 */
interface AuthRepository {
    val session: Flow<SessionState>
    suspend fun finishOnboarding()
    suspend fun signIn(email: String, password: String): Result<User>
    suspend fun signUp(name: String, email: String, password: String): Result<User>
    suspend fun continueAsGuest()
    suspend fun signOut()
}

class LocalAuthRepository(private val store: DataStore<Preferences>) : AuthRepository {
    override val session: Flow<SessionState> = store.data.map { prefs ->
        val email = prefs[EMAIL]
        SessionState(
            onboardingDone = prefs[ONBOARDING_DONE] ?: false,
            user = email?.let { User(prefs[NAME].orEmpty(), it) },
        )
    }

    override suspend fun finishOnboarding() {
        store.edit { it[ONBOARDING_DONE] = true }
    }

    override suspend fun signIn(email: String, password: String): Result<User> {
        validate(email, password)?.let { return Result.failure(IllegalArgumentException(it)) }
        val user = User(name = email.substringBefore('@'), email = email.trim())
        save(user)
        return Result.success(user)
    }

    override suspend fun signUp(name: String, email: String, password: String): Result<User> {
        if (name.isBlank()) return Result.failure(IllegalArgumentException(AuthError.NAME_REQUIRED))
        validate(email, password)?.let { return Result.failure(IllegalArgumentException(it)) }
        val user = User(name = name.trim(), email = email.trim())
        save(user)
        return Result.success(user)
    }

    // Имя гостя на экране берётся из ресурсов по GUEST_EMAIL; здесь хранится служебное значение.
    override suspend fun continueAsGuest() = save(User(name = "Гость", email = GUEST_EMAIL))

    override suspend fun signOut() {
        store.edit { it.remove(NAME); it.remove(EMAIL) }
    }

    private suspend fun save(user: User) {
        store.edit { it[NAME] = user.name; it[EMAIL] = user.email }
    }

    private fun validate(email: String, password: String): String? = when {
        !email.contains('@') -> AuthError.EMAIL_INVALID
        password.length < 6 -> AuthError.PASSWORD_SHORT
        else -> null
    }

    companion object {
        const val GUEST_EMAIL = "guest@local"
        private val ONBOARDING_DONE = booleanPreferencesKey("onboarding_done")
        private val NAME = stringPreferencesKey("user_name")
        private val EMAIL = stringPreferencesKey("user_email")
    }
}


/** Коды ошибок входа. Текст для ученика — в string resources (AuthScreen). */
object AuthError {
    const val NAME_REQUIRED = "name_required"
    const val EMAIL_INVALID = "email_invalid"
    const val PASSWORD_SHORT = "password_short"
}
