package app.duo.home

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.duo.home.core.icon.AppIconManager
import app.duo.home.core.theme.AppearanceSettings
import app.duo.home.core.util.InviteCodes
import app.duo.home.data.model.Family
import app.duo.home.data.model.Member
import app.duo.home.data.preferences.AppearancePreferences
import app.duo.home.data.preferences.LocalStatePreferences
import app.duo.home.domain.repository.AuthRepository
import app.duo.home.domain.repository.DeviceRegistration
import app.duo.home.domain.repository.FamilyRepository
import app.duo.home.domain.repository.UserRepository
import app.duo.home.widget.WidgetNav
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

/** Куда «впускать» пользователя: экраны-ворота определяются данными, а не императивной навигацией. */
enum class Gate { LOADING, AUTH, PROFILE_SETUP, PAIRING, HOME }

data class MainUiState(
    val gate: Gate = Gate.LOADING,
    val me: Member? = null,
    val family: Family? = null,
    val partner: Member? = null,
    /** Прозвище, которое мне дал партнёр (лежит в моём документе `families/{id}/members/{uid}`). */
    val myNickname: String = "",
    val newDeviceDialog: DeviceRegistration? = null,
    val celebrate: Boolean = false,
)

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class MainViewModel @Inject constructor(
    @dagger.hilt.android.qualifiers.ApplicationContext private val appContext: android.content.Context,
    private val appearance: AppearancePreferences,
    private val auth: AuthRepository,
    private val userRepository: UserRepository,
    private val familyRepository: FamilyRepository,
    private val localState: LocalStatePreferences,
    private val iconManager: AppIconManager,
    private val sanitizer: app.duo.home.data.maintenance.FamilyDataSanitizer,
) : ViewModel() {

    val settings: StateFlow<AppearanceSettings?> = appearance.settings
        .stateIn(viewModelScope, SharingStarted.Eagerly, null)

    /** uid, для которого завершилась регистрация устройства (профиль гарантированно загружен). */
    private val bootstrappedUid = MutableStateFlow<String?>(null)
    private val newDeviceDialog = MutableStateFlow<DeviceRegistration?>(null)
    private val celebrationDismissed = MutableStateFlow<String?>(null)

    /** Payload из QR/deep-link `duo://join`, пришедший до входа. */
    val pendingJoin = MutableStateFlow<InviteCodes.JoinPayload?>(null)

    private val me: StateFlow<Member?> = userRepository.observeMe()
        .stateIn(viewModelScope, SharingStarted.Eagerly, null)

    private val family = me.flatMapLatest { m ->
        val id = m?.familyId
        if (id.isNullOrBlank()) flowOf(null) else familyRepository.observeFamily(id)
    }.stateIn(viewModelScope, SharingStarted.Eagerly, null)

    private val members = me.flatMapLatest { m ->
        val id = m?.familyId
        if (id.isNullOrBlank()) flowOf(emptyList()) else familyRepository.observeMembers(id)
    }.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    val uiState: StateFlow<MainUiState> = combine<Any?, MainUiState>(
        auth.authState(), bootstrappedUid, me, family, members,
        newDeviceDialog, localState.celebratedFamilyId, celebrationDismissed,
    ) { values ->
        @Suppress("UNCHECKED_CAST")
        val uid = values[0] as String?
        val booted = values[1] as String?
        val member = values[2] as Member?
        val fam = values[3] as Family?
        val memberList = values[4] as List<Member>
        val dialog = values[5] as DeviceRegistration?
        val celebrated = values[6] as String?
        val dismissed = values[7] as String?

        val gate = when {
            uid == null -> Gate.AUTH
            booted != uid -> Gate.LOADING
            member == null || !member.isProfileComplete -> Gate.PROFILE_SETUP
            !member.hasFamily -> Gate.PAIRING
            else -> Gate.HOME
        }
        val partner = memberList.firstOrNull { it.uid != uid }
        val myNickname = memberList.firstOrNull { it.uid == uid }?.customNicknameByPartner.orEmpty()
        val celebrate = gate == Gate.HOME && fam != null && fam.isComplete &&
            celebrated != fam.id && dismissed != fam.id
        MainUiState(gate = gate, me = member, family = fam, partner = partner, myNickname = myNickname, newDeviceDialog = dialog, celebrate = celebrate)
    }.stateIn(viewModelScope, SharingStarted.Eagerly, MainUiState())

    init {
        // Санитайзер (0.8.2.1): один раз на семью и сборку вычищаем следы тестовой половинки и демо-сидера.
        viewModelScope.launch {
            uiState.map { it.takeIf { st -> st.gate == Gate.HOME }?.me?.familyId }
                .filterNotNull().filter { it.isNotBlank() }.distinctUntilChanged()
                .collect { fid ->
                    val report = sanitizer.autoRun(fid) ?: return@collect
                    if (!report.isEmpty) runCatching { android.widget.Toast.makeText(appContext, "🧹 ${report.summary()}", android.widget.Toast.LENGTH_LONG).show() }
                }
        }
        viewModelScope.launch {
            auth.authState().collect { uid ->
                if (uid == null) {
                    bootstrappedUid.value = null
                    newDeviceDialog.value = null
                } else {
                    bootstrap(uid)
                }
            }
        }
    }

    private suspend fun bootstrap(uid: String) {
        val registration = userRepository.registerCurrentDevice().getOrNull()
        bootstrappedUid.value = uid
        if (registration != null && registration.isNewDevice) {
            val key = "$uid:${registration.device.deviceId}"
            if (localState.newDeviceDialogShownFor() != key) newDeviceDialog.value = registration
        }
    }

    /** Ответ на диалог «Сделать этот смартфон основным?» */
    fun onNewDeviceChoice(makePrimary: Boolean) {
        val reg = newDeviceDialog.value ?: return
        viewModelScope.launch {
            if (makePrimary) userRepository.setPrimaryDevice(reg.device.deviceId)
            localState.markNewDeviceDialogShown("${reg.member.uid}:${reg.device.deviceId}")
            newDeviceDialog.value = null
        }
    }

    fun onCelebrationFinished() {
        val id = family.value?.id ?: return
        celebrationDismissed.value = id
        viewModelScope.launch {
            localState.markCelebrated(id)
            // P2-7: после сопряжения — точечный тур по главному экрану (coach marks).
            localState.setCoachMarksPending(true)
        }
    }

    /** Запоминаем желаемую иконку; реальная смена произойдёт в фоне (см. [AppIconManager]). */
    fun syncAppIcon(systemDark: Boolean) {
        val s = settings.value ?: return
        runCatching { iconManager.sync(s, systemDark) }
    }

    /** Приложение ушло в фон — безопасно переключить alias иконки. */
    fun applyPendingIcon() = iconManager.applyPendingIfAny()

    /** Виджет на рабочем столе перерисовывается, когда пользователь уходит из приложения. */
    fun refreshWidget() {
        viewModelScope.launch { app.duo.home.widget.DuoWidget.refresh(appContext) }
    }

    /** Иконка, которая сейчас соответствует настройкам (для брендового сплэша). */
    fun currentIcon(settings: AppearanceSettings, systemDark: Boolean): app.duo.home.core.theme.DuoIcon =
        iconManager.resolve(settings, systemDark)

    /** Вкладка, которую нужно открыть по тапу на уведомление (today / tasks / finance / kitchen). */
    val pendingTab = MutableStateFlow<String?>(null)

    fun onDeepLink(raw: String?) {
        InviteCodes.parseQrPayload(raw)?.let { pendingJoin.value = it; return }
        // Диплинки виджета (duo://widget_nav/…) и уведомлений (today/tasks/…) → вкладки «Дома».
        WidgetNav.parse(raw)?.let { pendingTab.value = it }
    }

    fun consumePendingTab() {
        pendingTab.value = null
    }

    fun consumePendingJoin() {
        pendingJoin.value = null
    }

    companion object {
        /** Все маршруты, которые понимает нижняя навигация (см. [WidgetNav.ROUTES]). */
        val DEEP_LINK_TABS: Set<String> = WidgetNav.ROUTES
    }
}
