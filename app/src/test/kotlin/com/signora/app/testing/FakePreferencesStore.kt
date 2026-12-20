package com.signora.app.testing

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.emptyPreferences
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** DataStore в памяти для JVM-тестов. [failIf] — запись, которую надо «уронить» (сбой посреди работы). */
class FakePreferencesStore(
    initial: Preferences = emptyPreferences(),
    var failIf: (old: Preferences, new: Preferences) -> Boolean = { _, _ -> false },
) : DataStore<Preferences> {
    private val state = MutableStateFlow(initial)
    private val mutex = Mutex()

    override val data: Flow<Preferences> = state

    val current: Preferences get() = state.value

    override suspend fun updateData(transform: suspend (t: Preferences) -> Preferences): Preferences = mutex.withLock {
        val next = transform(state.value)
        if (failIf(state.value, next)) error("сбой записи")
        state.value = next
        next
    }
}
