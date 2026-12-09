package com.sirsoulcats.duo.data.local

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton

private val Context.sessionDataStore: DataStore<Preferences> by preferencesDataStore(name = "duo_session")

/** Локальные настройки сессии (DataStore Preferences). */
@Singleton
class SessionPreferences @Inject constructor(
    @ApplicationContext private val context: Context,
) {
    val lastEmail: Flow<String> = context.sessionDataStore.data
        .catch { error ->
            // При повреждении файла настроек показываем пустое значение, а не падаем.
            if (error is IOException) emit(emptyPreferences()) else throw error
        }
        .map { preferences -> preferences[LAST_EMAIL].orEmpty() }

    suspend fun saveLastEmail(email: String) {
        context.sessionDataStore.edit { preferences ->
            preferences[LAST_EMAIL] = email
        }
    }

    private companion object {
        val LAST_EMAIL = stringPreferencesKey("last_email")
    }
}
