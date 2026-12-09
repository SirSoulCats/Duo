package app.duo.home.ui.profile

import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.duo.home.core.haptics.DuoHaptics
import app.duo.home.core.util.Dates
import app.duo.home.core.util.ImageCompressor
import app.duo.home.data.model.Member
import app.duo.home.domain.repository.UserRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.LocalDate
import javax.inject.Inject

/** Поля профиля, общие для онбординга и редактирования в настройках. */
data class ProfileFormState(
    val displayName: String = "",
    val affectionateTitle: String = "",
    val avatarBase64: String = "",
    val avatarColorHex: String = "#C9825B",
    val birthDate: LocalDate? = null,
    val pendingCrop: Bitmap? = null,
    val saving: Boolean = false,
    val error: String? = null,
) {
    val canSave: Boolean get() = displayName.trim().length >= 2 && !saving
}

/** Шаг 2 онбординга: имя, ласковое обращение, аватарка, цвет, дата рождения. */
@HiltViewModel
class ProfileSetupViewModel @Inject constructor(
    @ApplicationContext private val context: Context,
    private val userRepository: UserRepository,
    private val haptics: DuoHaptics,
) : ViewModel() {

    private val _state = MutableStateFlow(ProfileFormState())
    val state: StateFlow<ProfileFormState> = _state

    fun onName(v: String) = _state.update { it.copy(displayName = v, error = null) }
    fun onAffectionateTitle(v: String) = _state.update { it.copy(affectionateTitle = v) }
    fun onColor(hex: String) = _state.update { it.copy(avatarColorHex = hex) }
    fun onBirthDate(d: LocalDate?) = _state.update { it.copy(birthDate = d) }

    fun onImagePicked(uri: Uri?) {
        if (uri == null) return
        viewModelScope.launch {
            val bitmap = ImageCompressor.loadBitmap(context, uri)
            if (bitmap == null) {
                _state.update { it.copy(error = "Не удалось открыть фото. Попробуйте другое.") }
            } else {
                _state.update { it.copy(pendingCrop = bitmap) }
            }
        }
    }

    fun onCameraBitmap(bitmap: Bitmap?) {
        if (bitmap == null) return
        _state.update { it.copy(pendingCrop = bitmap) }
    }

    fun onCropCancelled() = _state.update { it.copy(pendingCrop = null) }

    fun onCropped(square: Bitmap) {
        viewModelScope.launch {
            val base64 = withContext(Dispatchers.Default) { ImageCompressor.avatarBase64(square) }
            _state.update { it.copy(avatarBase64 = base64, pendingCrop = null) }
            haptics.tap()
        }
    }

    fun removeAvatar() = _state.update { it.copy(avatarBase64 = "") }

    fun save() {
        val s = _state.value
        if (!s.canSave) return
        _state.update { it.copy(saving = true, error = null) }
        viewModelScope.launch {
            val member = Member(
                displayName = s.displayName.trim(),
                affectionateTitle = s.affectionateTitle.trim(),
                avatarBase64Webp = s.avatarBase64,
                avatarColorHex = s.avatarColorHex,
                birthDate = s.birthDate?.let(Dates::toIso),
            )
            userRepository.saveProfile(member).fold(
                onSuccess = { haptics.success() },
                onFailure = { e -> _state.update { it.copy(saving = false, error = e.message ?: "Не удалось сохранить профиль") } },
            )
        }
    }

    fun clearError() = _state.update { it.copy(error = null) }
}
