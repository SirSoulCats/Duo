package app.duo.home.core.voice

import android.Manifest
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.SpeechRecognizer
import android.speech.RecognizerIntent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.MicNone
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat

/**
 * Голосовой ввод (Фаза 10): системный SpeechRecognizer, русский, on-device.
 * Кнопка сама запрашивает RECORD_AUDIO; текст отдаётся как есть — «умную»
 * обработку (заголовок + дата) делает вызывающий через Gemini при наличии ключа.
 */
class VoiceInput(context: Context) {

    private val appContext = context.applicationContext
    private var recognizer: SpeechRecognizer? = null

    fun start(onText: (String) -> Unit, onError: (String) -> Unit) {
        if (!SpeechRecognizer.isRecognitionAvailable(appContext)) {
            onError("Распознавание речи недоступно на этом устройстве")
            return
        }
        runCatching { recognizer?.destroy() }
        val r = SpeechRecognizer.createSpeechRecognizer(appContext)
        recognizer = r
        r.setRecognitionListener(object : RecognitionListener {
            override fun onResults(results: Bundle?) {
                val text = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                    ?.firstOrNull()?.trim().orEmpty()
                if (text.isNotEmpty()) onText(text) else onError("Не разобрал речь, попробуйте ещё")
            }

            override fun onError(error: Int) {
                onError(
                    when (error) {
                        SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> "Нет доступа к микрофону"
                        SpeechRecognizer.ERROR_NO_MATCH -> "Не разобрал речь, попробуйте ещё"
                        SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> "Тишина — попробуйте снова"
                        else -> "Голос не распознан ($error)"
                    },
                )
            }

            override fun onReadyForSpeech(params: Bundle?) = Unit
            override fun onBeginningOfSpeech() = Unit
            override fun onRmsChanged(rmsdB: Float) = Unit
            override fun onBufferReceived(buffer: ByteArray?) = Unit
            override fun onEndOfSpeech() = Unit
            override fun onPartialResults(partialResults: Bundle?) = Unit
            override fun onEvent(eventType: Int, params: Bundle?) = Unit
        })
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, "ru-RU")
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, "ru-RU")
            putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
            putExtra(RecognizerIntent.EXTRA_PROMPT, "Говорите…")
        }
        runCatching { r.startListening(intent) }
            .onFailure { onError("Не удалось запустить микрофон: ${it.message}") }
    }

    fun destroy() {
        runCatching { recognizer?.destroy() }
        recognizer = null
    }
}

/**
 * Кнопка микрофона для полей ввода: запрос разрешения → запись → [onText].
 * Слушатель уничтожается вместе с композицией.
 */
@Composable
fun VoiceMicIcon(
    onText: (String) -> Unit,
    onError: (String) -> Unit = {},
    modifier: Modifier = Modifier,
    tint: Color = androidx.compose.material3.LocalContentColor.current,
) {
    val context = LocalContext.current
    var listening by remember { mutableStateOf(false) }
    val input = remember { VoiceInput(context) }
    DisposableEffect(Unit) { onDispose { input.destroy() } }

    fun begin() {
        listening = true
        input.start(
            onText = { listening = false; onText(it) },
            onError = { listening = false; onError(it) },
        )
    }

    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) begin() else {
            listening = false
            onError("Нужен доступ к микрофону")
        }
    }

    IconButton(
        onClick = {
            if (listening) {
                input.destroy()
                listening = false
            } else if (ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == android.content.pm.PackageManager.PERMISSION_GRANTED) {
                begin()
            } else {
                launcher.launch(Manifest.permission.RECORD_AUDIO)
            }
        },
        modifier = modifier.size(40.dp),
    ) {
        Icon(
            imageVector = if (listening) Icons.Filled.Mic else Icons.Filled.MicNone,
            contentDescription = if (listening) "Остановить запись" else "Голосовой ввод",
            tint = if (listening) androidx.compose.material3.MaterialTheme.colorScheme.primary else tint,
        )
    }
}
