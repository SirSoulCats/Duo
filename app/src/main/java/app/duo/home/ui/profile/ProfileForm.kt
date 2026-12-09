package app.duo.home.ui.profile

import android.Manifest
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AddPhotoAlternate
import androidx.compose.material.icons.filled.Cake
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.PhotoCamera
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import app.duo.home.core.designsystem.ColorPickerDialog
import app.duo.home.core.designsystem.ColorSwatchRow
import app.duo.home.core.designsystem.DuoAvatar
import app.duo.home.core.designsystem.parseHexColor
import app.duo.home.core.util.Dates
import java.time.LocalDate

/** Палитра персональных акцентов (подсветка моих задач/расходов). */
val AccentPresets = listOf(
    Color(0xFFC9825B), Color(0xFF7FA37F), Color(0xFF8B7BB8), Color(0xFF4A90A4),
    Color(0xFFE58F6B), Color(0xFFA64B5C), Color(0xFF5FA68A), Color(0xFFE0585B),
)

fun Color.toHex(): String = "#%06X".format(0xFFFFFF and toArgb())

/**
 * Общая форма профиля: аватарка (галерея/камера + круговая обрезка), имя, ласковое обращение,
 * акцентный цвет и дата рождения.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ProfileForm(
    state: ProfileFormState,
    onName: (String) -> Unit,
    onAffectionateTitle: (String) -> Unit,
    onColor: (String) -> Unit,
    onBirthDate: (LocalDate?) -> Unit,
    onImagePicked: (Uri?) -> Unit,
    onCameraBitmap: (Bitmap?) -> Unit,
    onRemoveAvatar: () -> Unit,
    onCropCancelled: () -> Unit,
    onCropped: (Bitmap) -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val pickImage = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { onImagePicked(it) }
    val takePhoto = rememberLauncherForActivityResult(ActivityResultContracts.TakePicturePreview()) { onCameraBitmap(it) }
    val cameraPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) takePhoto.launch(null)
    }
    var showColorPicker by remember { mutableStateOf(false) }
    var showDatePicker by remember { mutableStateOf(false) }

    Column(modifier = modifier) {
        // --- Аватарка ---
        Row(verticalAlignment = Alignment.CenterVertically) {
            DuoAvatar(
                name = state.displayName.ifBlank { "?" },
                avatarBase64 = state.avatarBase64,
                colorHex = state.avatarColorHex,
                size = 96.dp,
            )
            Spacer(Modifier.size(16.dp))
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilledTonalIconButton(onClick = {
                        pickImage.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                    }) { Icon(Icons.Filled.AddPhotoAlternate, contentDescription = "Выбрать из галереи") }
                    FilledTonalIconButton(onClick = {
                        val granted = ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED
                        if (granted) takePhoto.launch(null) else cameraPermission.launch(Manifest.permission.CAMERA)
                    }) { Icon(Icons.Filled.PhotoCamera, contentDescription = "Сделать фото") }
                    if (state.avatarBase64.isNotBlank()) {
                        FilledTonalIconButton(onClick = onRemoveAvatar) { Icon(Icons.Filled.Delete, contentDescription = "Убрать фото") }
                    }
                }
                Text(
                    "Фото сожмётся до 256×256 WebP (~15 КБ) и будет видно партнёру.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }

        Spacer(Modifier.height(20.dp))
        OutlinedTextField(
            value = state.displayName,
            onValueChange = onName,
            label = { Text("Как вас зовут?") },
            singleLine = true,
            supportingText = { Text("Имя увидит партнёр в приложении") },
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words, imeAction = ImeAction.Next),
            modifier = Modifier.fillMaxWidth(),
        )
        Spacer(Modifier.height(8.dp))
        OutlinedTextField(
            value = state.affectionateTitle,
            onValueChange = onAffectionateTitle,
            label = { Text("Ласковое обращение") },
            singleLine = true,
            placeholder = { Text("Любимый / Солнышко") },
            supportingText = { Text("Так вы будете подписаны в уведомлениях у партнёра") },
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences, imeAction = ImeAction.Done),
            modifier = Modifier.fillMaxWidth(),
        )

        Spacer(Modifier.height(16.dp))
        Text("Ваш цвет", style = MaterialTheme.typography.titleSmall)
        Text(
            "Им подсветятся ваши задачи и расходы",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(10.dp))
        Row(Modifier.horizontalScroll(rememberScrollState())) {
            ColorSwatchRow(
                colors = AccentPresets,
                selected = parseHexColor(state.avatarColorHex),
                onSelect = { onColor(it.toHex()) },
                trailing = {
                    FilledTonalIconButton(onClick = { showColorPicker = true }) {
                        Icon(Icons.Filled.Palette, contentDescription = "Свой цвет")
                    }
                },
            )
        }

        Spacer(Modifier.height(16.dp))
        OutlinedButton(onClick = { showDatePicker = true }, modifier = Modifier.fillMaxWidth()) {
            Icon(Icons.Filled.Cake, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.size(8.dp))
            Text(state.birthDate?.let { "День рождения: ${Dates.human(Dates.toIso(it))}" } ?: "Указать день рождения")
        }
        if (state.birthDate != null) {
            TextButton(onClick = { onBirthDate(null) }) { Text("Убрать дату") }
        }
    }

    if (showColorPicker) {
        ColorPickerDialog(
            title = "Ваш цвет",
            initial = parseHexColor(state.avatarColorHex),
            onDismiss = { showColorPicker = false },
            onConfirm = { onColor(it.toHex()); showColorPicker = false },
        )
    }

    if (showDatePicker) {
        val pickerState = rememberDatePickerState(
            initialSelectedDateMillis = state.birthDate?.let(Dates::localDateToUtcMillis)
                ?: Dates.localDateToUtcMillis(LocalDate.now().minusYears(25)),
        )
        DatePickerDialog(
            onDismissRequest = { showDatePicker = false },
            confirmButton = {
                TextButton(onClick = {
                    pickerState.selectedDateMillis?.let { millis ->
                        onBirthDate(java.time.Instant.ofEpochMilli(millis).atZone(java.time.ZoneOffset.UTC).toLocalDate())
                    }
                    showDatePicker = false
                }) { Text("Готово") }
            },
            dismissButton = { TextButton(onClick = { showDatePicker = false }) { Text("Отмена") } },
        ) {
            DatePicker(state = pickerState, showModeToggle = true)
        }
    }

    state.pendingCrop?.let { bitmap ->
        AvatarCropDialog(source = bitmap, onDismiss = onCropCancelled, onCropped = onCropped)
    }
}
