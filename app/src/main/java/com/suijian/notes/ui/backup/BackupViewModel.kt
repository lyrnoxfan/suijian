package com.suijian.notes.ui.backup

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.suijian.notes.data.backup.BackupManager
import com.suijian.notes.data.backup.BackupPreview
import com.suijian.notes.data.backup.ImportMode
import com.suijian.notes.data.backup.ImportSummary
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.InputStream
import java.io.OutputStream

sealed interface BackupPhase {
    data object Idle : BackupPhase
    data object Exporting : BackupPhase
    data class ExportDone(val bytes: Long?) : BackupPhase
    data object Inspecting : BackupPhase
    data class ReadyToImport(
        val preview: BackupPreview,
        val mode: ImportMode = ImportMode.SKIP_DUPLICATES,
    ) : BackupPhase
    data object Importing : BackupPhase
    data class ImportDone(val summary: ImportSummary) : BackupPhase
    data class Failed(val message: String, val duringImport: Boolean) : BackupPhase
}

data class BackupUiState(
    val phase: BackupPhase = BackupPhase.Idle,
)

class BackupViewModel(
    private val backupManager: BackupManager,
) : ViewModel() {

    private val _state = MutableStateFlow(BackupUiState())
    val state: StateFlow<BackupUiState> = _state.asStateFlow()

    private var pendingImportBytes: ByteArray? = null

    fun reset() {
        _state.value = BackupUiState()
        pendingImportBytes = null
    }

    fun export(uri: Uri, prepare: suspend (Uri) -> OutputStream?) {
        val manager = backupManager
        _state.update { it.copy(phase = BackupPhase.Exporting) }
        viewModelScope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    val stream = prepare(uri) ?: error("无法写入所选位置")
                    stream.use { manager.exportTo(it) }
                }
            }
            result.onSuccess {
                _state.update { it.copy(phase = BackupPhase.ExportDone(null)) }
            }.onFailure { error ->
                _state.update {
                    it.copy(
                        phase = BackupPhase.Failed(
                            "备份导出失败：${error.message ?: "无法写入所选位置"}。现有笔记未受影响。",
                            duringImport = false,
                        ),
                    )
                }
            }
        }
    }

    /**
     * Reads the chosen file once into memory (bounded), validates it fully, then exposes a preview.
     * The database is not touched until [confirmImport].
     */
    fun inspect(maxBytes: Long = 512L * 1024 * 1024, read: suspend () -> InputStream?) {
        val manager = backupManager
        _state.update { it.copy(phase = BackupPhase.Inspecting) }
        viewModelScope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    val stream = read() ?: error("无法读取所选文件，请重新选择")
                    // Bound the read itself: a huge file must fail before it can exhaust memory.
                    val bytes = stream.use { input ->
                        val buffer = java.io.ByteArrayOutputStream()
                        val chunk = ByteArray(DEFAULT_BUFFER_SIZE)
                        var total = 0L
                        while (true) {
                            val n = input.read(chunk)
                            if (n < 0) break
                            total += n
                            if (total > maxBytes) error("备份文件过大，无法导入")
                            buffer.write(chunk, 0, n)
                        }
                        buffer.toByteArray()
                    }
                    val parsed = manager.readForPreview(bytes.inputStream())
                    pendingImportBytes = bytes
                    parsed
                }
            }
            result.onSuccess { parsed ->
                val preview = parsed.preview
                _state.update { it.copy(phase = BackupPhase.ReadyToImport(preview)) }
            }.onFailure { error ->
                pendingImportBytes = null
                _state.update {
                    it.copy(
                        phase = BackupPhase.Failed(
                            error.message ?: "无法读取备份文件，已取消导入",
                            duringImport = true,
                        ),
                    )
                }
            }
        }
    }

    fun setMode(mode: ImportMode) {
        val phase = _state.value.phase
        if (phase is BackupPhase.ReadyToImport) {
            _state.update { it.copy(phase = phase.copy(mode = mode)) }
        }
    }

    fun confirmImport() {
        val manager = backupManager
        val phase = _state.value.phase as? BackupPhase.ReadyToImport ?: return
        val bytes = pendingImportBytes ?: run {
            _state.update {
                it.copy(phase = BackupPhase.Failed("导入数据已失效，请重新选择备份文件", duringImport = true))
            }
            return
        }
        _state.update { it.copy(phase = BackupPhase.Importing) }
        viewModelScope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    // Validate again inside import() so a stale or tampered buffer cannot bypass checks.
                    manager.import(bytes.inputStream(), phase.mode)
                }
            }
            result.onSuccess { summary ->
                pendingImportBytes = null
                _state.update { it.copy(phase = BackupPhase.ImportDone(summary)) }
            }.onFailure { error ->
                _state.update {
                    it.copy(
                        phase = BackupPhase.Failed(
                            "导入失败：${error.message ?: "文件无效"}。本地笔记没有任何改动。",
                            duringImport = true,
                        ),
                    )
                }
            }
        }
    }

    fun dismissError() {
        _state.value = BackupUiState()
    }
}
