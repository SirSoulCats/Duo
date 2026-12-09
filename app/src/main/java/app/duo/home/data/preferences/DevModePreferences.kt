package app.duo.home.data.preferences

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import javax.inject.Inject
import javax.inject.Singleton

private val Context.devDataStore: DataStore<Preferences> by preferencesDataStore(name = "dev_mode")

/**
 * Настройки «Режима разработчика» (Настройки → Разработчику).
 * Хранятся только на телефоне и стираются [app.duo.home.core.util.DevResetGuard] при новой сборке.
 */
@Singleton
class DevModePreferences @Inject constructor(
    @ApplicationContext private val context: Context,
) {
    private object Keys {
        val FAKE_PARTNER = booleanPreferencesKey("fake_partner")
        val FAKE_PARTNER_NICKNAME = stringPreferencesKey("fake_partner_nickname")
        val MY_NICKNAME_FROM_FAKE = stringPreferencesKey("my_nickname_from_fake")
    }

    data class State(
        val fakePartner: Boolean = false,
        /** Как я называю тестовую половинку (аналог `customNicknameByPartner` в её документе). */
        val fakePartnerNickname: String = "",
        /** Как тестовая половинка называет меня. */
        val myNicknameFromFake: String = "",
    )

    val state: Flow<State> = context.devDataStore.data.map { p ->
        State(
            fakePartner = p[Keys.FAKE_PARTNER] ?: false,
            fakePartnerNickname = p[Keys.FAKE_PARTNER_NICKNAME].orEmpty(),
            myNicknameFromFake = p[Keys.MY_NICKNAME_FROM_FAKE].orEmpty(),
        )
    }

    suspend fun setFakePartner(enabled: Boolean) {
        context.devDataStore.edit { it[Keys.FAKE_PARTNER] = enabled }
    }

    suspend fun setFakePartnerNickname(nickname: String) {
        context.devDataStore.edit { it[Keys.FAKE_PARTNER_NICKNAME] = nickname.trim() }
    }

    suspend fun setMyNicknameFromFake(nickname: String) {
        context.devDataStore.edit { it[Keys.MY_NICKNAME_FROM_FAKE] = nickname.trim() }
    }
}
