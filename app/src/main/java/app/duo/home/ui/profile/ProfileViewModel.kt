package app.duo.home.ui.profile

import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.duo.home.core.haptics.DuoHaptics
import app.duo.home.core.util.Dates
import app.duo.home.core.util.ImageCompressor
import app.duo.home.data.model.Family
import app.duo.home.data.model.Member
import app.duo.home.domain.repository.AuthRepository
import app.duo.home.domain.repository.FamilyRepository
import app.duo.home.domain.repository.UserRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.LocalDate
import javax.inject.Inject

data class ProfileUiState(
    val me: Member? = null,
    val partner: Member? = null,
    val family: Family? = null,
    val currentDeviceId: String = "",
    val form: ProfileFormState = ProfileFormState(),
    val formDirty: Boolean = false,
    val partnerNickname: String = "",
    /** Прозвище, которое партнёр дал мне (из моего документа в семье). */
    val myNicknameFromPartner: String = "",
    val familyName: String = "",
    val relationshipStart: LocalDate? = null,
    val message: String? = null,
)

/** Экран «Профиль и пара»: редактирование себя, прозвище партнёра, дата начала отношений, устройства. */
@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class ProfileViewModel @Inject constructor(
    @ApplicationContext private val context: Context,
    private val auth: AuthRepository,
    private val userRepository: UserRepository,
    private val familyRepository: FamilyRepository,
    private val haptics: DuoHaptics,
) : ViewModel() {

    private val _state = MutableStateFlow(ProfileUiState())
    val state: StateFlow<ProfileUiState> = _state

    private var formInitialized = false
    private var pairInitialized = false

    init {
        viewModelScope.launch { _state.update { it.copy(currentDeviceId = userRepository.currentDeviceId()) } }
        viewModelScope.launch {
            val me = userRepository.observeMe()
            val family = me.flatMapLatest { m -> if (m?.familyId.isNullOrBlank()) flowOf(null) else familyRepository.observeFamily(m!!.familyId) }
            val members = me.flatMapLatest { m -> if (m?.familyId.isNullOrBlank()) flowOf(emptyList()) else familyRepository.observeMembers(m!!.familyId) }
            combine(me, family, members) { m, f, list -> Triple(m, f, list) }.collect { (m, f, list) ->
                val partner = list.firstOrNull { it.uid != m?.uid }
                val myNickname = list.firstOrNull { it.uid == m?.uid }?.customNicknameByPartner.orEmpty()
                _state.update { s ->
                    var next = s.copy(me = m, family = f, partner = partner, myNicknameFromPartner = myNickname)
                    if (m != null && !formInitialized) {
                        formInitialized = true
                        next = next.copy(
                            form = ProfileFormState(
                                displayName = m.displayName,
                                affectionateTitle = m.affectionateTitle,
                                avatarBase64 = m.avatarBase64Webp,
                                avatarColorHex = m.avatarColorHex,
                                birthDate = Dates.fromIso(m.birthDate),
                            ),
                        )
                    }
                    if (f != null && !pairInitialized) {
                        pairInitialized = true
                        next = next.copy(
                            familyName = f.familyName,
                            relationshipStart = Dates.fromIso(f.relationshipStartDate),
                            partnerNickname = partner?.customNicknameByPartner.orEmpty(),
                        )
                    } else if (partner != null && next.partnerNickname.isEmpty() && partner.customNicknameByPartner.isNotEmpty()) {
                        next = next.copy(partnerNickname = partner.customNicknameByPartner)
                    }
                    next
                }
            }
        }
    }

    private fun editForm(block: (ProfileFormState) -> ProfileFormState) =
        _state.update { it.copy(form = block(it.form), formDirty = true) }

    fun onName(v: String) = editForm { it.copy(displayName = v) }
    fun onAffectionateTitle(v: String) = editForm { it.copy(affectionateTitle = v) }
    fun onColor(hex: String) = editForm { it.copy(avatarColorHex = hex) }
    fun onBirthDate(d: LocalDate?) = editForm { it.copy(birthDate = d) }
    fun removeAvatar() = editForm { it.copy(avatarBase64 = "") }
    fun onCropCancelled() = _state.update { it.copy(form = it.form.copy(pendingCrop = null)) }

    fun onImagePicked(uri: Uri?) {
        if (uri == null) return
        viewModelScope.launch {
            val bmp = ImageCompressor.loadBitmap(context, uri)
            if (bmp == null) _state.update { it.copy(message = "Не удалось открыть фото") }
            else _state.update { it.copy(form = it.form.copy(pendingCrop = bmp)) }
        }
    }

    fun onCameraBitmap(bitmap: Bitmap?) {
        if (bitmap != null) _state.update { it.copy(form = it.form.copy(pendingCrop = bitmap)) }
    }

    fun onCropped(square: Bitmap) {
        viewModelScope.launch {
            val base64 = withContext(Dispatchers.Default) { ImageCompressor.avatarBase64(square) }
            editForm { it.copy(avatarBase64 = base64, pendingCrop = null) }
            haptics.tap()
        }
    }

    fun saveProfile() {
        val s = _state.value
        val me = s.me ?: return
        if (!s.form.canSave) return
        _state.update { it.copy(form = it.form.copy(saving = true)) }
        viewModelScope.launch {
            val updated = me.copy(
                displayName = s.form.displayName.trim(),
                affectionateTitle = s.form.affectionateTitle.trim(),
                avatarBase64Webp = s.form.avatarBase64,
                avatarColorHex = s.form.avatarColorHex,
                birthDate = s.form.birthDate?.let(Dates::toIso),
            )
            userRepository.saveProfile(updated).fold(
                onSuccess = {
                    haptics.success()
                    _state.update { it.copy(form = it.form.copy(saving = false), formDirty = false, message = "Профиль сохранён ✨") }
                },
                onFailure = { e -> _state.update { it.copy(form = it.form.copy(saving = false), message = e.message) } },
            )
        }
    }

    fun onPartnerNickname(v: String) = _state.update { it.copy(partnerNickname = v) }
    fun savePartnerNickname() {
        val s = _state.value
        val partner = s.partner ?: return
        val familyId = s.me?.familyId ?: return
        viewModelScope.launch {
            userRepository.setPartnerNickname(familyId, partner.uid, s.partnerNickname).fold(
                onSuccess = { haptics.tap(); _state.update { it.copy(message = "Теперь ${partner.displayName} для вас — «${s.partnerNickname.trim()}» 💛") } },
                onFailure = { e -> _state.update { it.copy(message = e.message) } },
            )
        }
    }

    fun onFamilyName(v: String) = _state.update { it.copy(familyName = v.take(40)) }
    fun onRelationshipStart(d: LocalDate?) = _state.update { it.copy(relationshipStart = d) }
    fun saveFamily() {
        val s = _state.value
        val family = s.family ?: return
        viewModelScope.launch {
            familyRepository.updateFamily(family.id, s.familyName, s.relationshipStart?.let(Dates::toIso)).fold(
                onSuccess = { haptics.tap(); _state.update { it.copy(message = "Сохранили данные дома 🏡") } },
                onFailure = { e -> _state.update { it.copy(message = e.message) } },
            )
        }
    }

    fun makePrimary(deviceId: String) {
        viewModelScope.launch {
            userRepository.setPrimaryDevice(deviceId).fold(
                onSuccess = { haptics.tap(); _state.update { it.copy(message = "Основной телефон обновлён 📱") } },
                onFailure = { e -> _state.update { it.copy(message = e.message) } },
            )
        }
    }

    fun removeDevice(deviceId: String) {
        viewModelScope.launch {
            userRepository.removeDevice(deviceId).fold(
                onSuccess = { _state.update { it.copy(message = "Устройство удалено из списка") } },
                onFailure = { e -> _state.update { it.copy(message = e.message) } },
            )
        }
    }

    fun clearMessage() = _state.update { it.copy(message = null) }

    fun signOut() {
        viewModelScope.launch { auth.signOut() }
    }
}
