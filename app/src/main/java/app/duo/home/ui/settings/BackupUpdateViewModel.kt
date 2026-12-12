package app.duo.home.ui.settings

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.duo.home.core.util.AppUpdater
import app.duo.home.core.util.BuildInfo
import app.duo.home.core.util.Dates
import app.duo.home.data.backup.FamilyBackup
import app.duo.home.domain.repository.UserRepository
import com.google.firebase.firestore.FirebaseFirestore
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import java.io.File
import javax.inject.Inject

/**
 * «Бэкап и обновления»: полный экспорт/импорт JSON-бэкапа семьи (все подколлекции
 * `families/{id}/…`) и авто-проверка новых версий через GitHub Releases API.
 */
@HiltViewModel
class BackupUpdateViewModel @Inject constructor(
    @ApplicationContext private val context: Context,
    private val db: FirebaseFirestore,
    private val userRepository: UserRepository,
) : ViewModel() {

    sealed interface UiState {
        data object Idle : UiState
        data class Working(val message: String) : UiState
        data class Done(val message: String) : UiState
        data class Error(val message: String) : UiState
    }

    private val _state = MutableStateFlow<UiState>(UiState.Idle)
    val state: StateFlow<UiState> = _state

    /** Готовый файл бэкапа — после экспорта доступно «Поделиться». */
    private val _exportFile = MutableStateFlow<File?>(null)
    val exportFile: StateFlow<File?> = _exportFile

    private val _update = MutableStateFlow<UpdateCheck>(UpdateCheck.Idle)
    val update: StateFlow<UpdateCheck> = _update

    sealed interface UpdateCheck {
        data object Idle : UpdateCheck
        data object Checking : UpdateCheck
        data object UpToDate : UpdateCheck
        data class Found(val latest: AppUpdater.Latest) : UpdateCheck
        data object Failed : UpdateCheck
    }

    val currentVersion: String get() = BuildInfo.versionLabel

    /** Полный экспорт всех коллекций семьи в JSON. */
    fun export() {
        viewModelScope.launch {
            _state.value = UiState.Working("Собираем бэкап семьи…")
            runCatching {
                val me = userRepository.getMe() ?: error("Нет профиля")
                val fid = me.familyId.ifBlank { error("Сначала создайте пару") }
                val familyDoc = db.collection("families").document(fid).get().await()
                val collections = FamilyBackup.COLLECTIONS.associateWith { name ->
                    db.collection("families").document(fid).collection(name).get().await()
                        .documents
                        .mapNotNull { d -> d.data?.let { data -> d.id to data } }
                }
                val json = FamilyBackup.encode(
                    familyName = familyDoc.getString("familyName"),
                    relationshipStartDate = familyDoc.getString("relationshipStartDate"),
                    collections = collections,
                    exportedAt = Dates.now(),
                )
                val dir = File(context.cacheDir, "share").apply { mkdirs() }
                val file = File(dir, "Duo-backup-${java.time.LocalDate.now()}.json")
                withContext(Dispatchers.IO) { file.writeText(json) }
                file
            }.fold(
                onSuccess = { file ->
                    _exportFile.value = file
                    val kb = file.length() / 1024
                    _state.value = UiState.Done("Бэкап готов: ${file.name} (${kb} КБ). Отправьте его себе в заметки или на другое устройство.")
                },
                onFailure = { e ->
                    _state.value = UiState.Error("Не удалось собрать бэкап: ${e.message ?: e::class.java.simpleName}")
                },
            )
        }
    }

    /** Намерение «Поделиться» готовым файлом бэкапа. */
    fun shareIntent(): Intent? {
        val file = _exportFile.value ?: return null
        val uri = androidx.core.content.FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
        return Intent(Intent.ACTION_SEND).apply {
            type = "application/json"
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_TITLE, file.name)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
    }

    /** Импорт выбранного JSON-файла в ТЕКУЩУЮ семью (чужие бэкапы применять нельзя). */
    fun importFrom(uri: Uri) {
        viewModelScope.launch {
            _state.value = UiState.Working("Читаем файл…")
            runCatching {
                val text = withContext(Dispatchers.IO) {
                    context.contentResolver.openInputStream(uri)?.use { it.bufferedReader().readText() }
                } ?: error("Не удалось прочитать файл")
                val decoded = FamilyBackup.decode(text)
                val me = userRepository.getMe() ?: error("Нет профиля")
                val fid = me.familyId.ifBlank { error("Сначала создайте пару") }

                val familyPatch = buildMap {
                    decoded.familyName?.let { put("familyName", it) }
                    decoded.relationshipStartDate?.let { put("relationshipStartDate", it) }
                }
                if (familyPatch.isNotEmpty()) {
                    db.collection("families").document(fid).set(familyPatch, com.google.firebase.firestore.SetOptions.merge()).await()
                }
                var written = 0
                decoded.collections.forEach { (name, docs) ->
                    if (name !in FamilyBackup.COLLECTIONS) return@forEach
                    docs.docs.chunked(400).forEach { chunk ->
                        val batch = db.batch()
                        chunk.forEach { (id, data) ->
                            batch.set(db.collection("families").document(fid).collection(name).document(id), data)
                        }
                        batch.commit().await()
                        written += chunk.size
                    }
                }
                written
            }.fold(
                onSuccess = { written ->
                    _state.value = UiState.Done("Импорт завершён: записано документов — $written. Данные синхронизируются с Firestore.")
                },
                onFailure = { e ->
                    _state.value = UiState.Error("Импорт не удался: ${e.message ?: e::class.java.simpleName}")
                },
            )
        }
    }

    /** Проверка GitHub Releases: есть ли версия новее текущей. */
    fun checkUpdate() {
        viewModelScope.launch {
            _update.value = UpdateCheck.Checking
            val latest = runCatching { AppUpdater.checkUpdate() }.getOrNull()
            _update.value = when {
                latest != null -> UpdateCheck.Found(latest)
                else -> {
                    // Нет сети ИЛИ обновлений нет — различаем по отдельному fetch.
                    val any = runCatching { AppUpdater.fetchLatest() }.getOrNull()
                    when {
                        any == null -> UpdateCheck.Failed
                        AppUpdater.isNewer(any.tagName, app.duo.home.BuildConfig.VERSION_NAME) -> UpdateCheck.Found(any)
                        else -> UpdateCheck.UpToDate
                    }
                }
            }
        }
    }

    fun consumeMessage() = _state.update { UiState.Idle }
}
