package com.suijian.notes.ui.share

import android.content.Intent
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.suijian.notes.AppContainer
import com.suijian.notes.data.AttachmentStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

sealed interface SharePayload {
    data class Text(val subject: String?, val text: String) : SharePayload
    data class Image(val uri: Uri, val mimeType: String?, val label: String?) : SharePayload
    data class Unsupported(val reason: String) : SharePayload
    data object None : SharePayload
}

data class ShareIntakeUiState(
    val payload: SharePayload = SharePayload.None,
    val busy: Boolean = false,
    val error: String? = null,
    val createdNoteId: String? = null,
    /** Non-null if text was preserved but the image failed; user can still save the text. */
    val preservedText: String? = null,
    val imagePreviewFailed: String? = null,
)

class ShareIntakeViewModel(private val container: AppContainer) : ViewModel() {

    private val _state = MutableStateFlow(ShareIntakeUiState())
    val state: StateFlow<ShareIntakeUiState> = _state.asStateFlow()

    fun handle(intent: Intent?) {
        if (intent == null) {
            _state.update { it.copy(payload = SharePayload.None) }
            return
        }
        when (intent.action) {
            Intent.ACTION_SEND -> {
                val type = intent.type.orEmpty()
                val text = intent.getCharSequenceExtra(Intent.EXTRA_TEXT)?.toString()
                val imageUri = intent.getParcelableExtra(Intent.EXTRA_STREAM) as? Uri
                val payload = when {
                    type.startsWith("image/") && imageUri != null -> SharePayload.Image(
                        uri = imageUri,
                        mimeType = type,
                        label = intent.getCharSequenceExtra(Intent.EXTRA_TITLE)?.toString()
                            ?: imageUri.lastPathSegment,
                    )

                    type.startsWith("image/") && imageUri == null -> {
                        if (!text.isNullOrBlank()) {
                            SharePayload.Text(intent.getStringExtra(Intent.EXTRA_SUBJECT), text)
                        } else {
                            SharePayload.Unsupported("分享的图片不可读取，可能发送方没有提供文件。")
                        }
                    }

                    !text.isNullOrBlank() -> SharePayload.Text(intent.getStringExtra(Intent.EXTRA_SUBJECT), text)
                    else -> SharePayload.Unsupported("没有收到可保存的文本内容。")
                }
                _state.update {
                    it.copy(payload = payload, error = null, createdNoteId = null, preservedText = null)
                }
            }

            else -> _state.update { it.copy(payload = SharePayload.Unsupported("不支持的分享类型。")) }
        }
    }

    /** Plain text shares can be saved immediately; the editor opens for further edits. */
    fun saveText() {
        val payload = _state.value.payload as? SharePayload.Text ?: return
        val text = payload.text.trim()
        if (text.isEmpty()) {
            _state.update { it.copy(error = "分享内容为空，没有可保存的文字。") }
            return
        }
        _state.update { it.copy(busy = true, error = null) }
        viewModelScope.launch {
            runCatching {
                withContext(Dispatchers.IO) {
                    container.noteRepository.createNote(title = payload.subject.orEmpty().take(200), body = text)
                }
            }.onSuccess { note ->
                _state.update { it.copy(busy = false, createdNoteId = note.id) }
            }.onFailure { error ->
                _state.update {
                    it.copy(
                        busy = false,
                        error = "无法保存分享内容：${error.message ?: "本地存储不可用"}。文本已保留在此页面，你可以复制后重试。",
                    )
                }
            }
        }
    }

    /**
     * Image shares require an explicit confirmation because the app copies the file into its
     * private storage. If the copy fails, the note is not created and any accompanying text is kept.
     */
    fun saveImage() {
        val payload = _state.value.payload as? SharePayload.Image ?: return
        _state.update { it.copy(busy = true, error = null) }
        viewModelScope.launch {
            val note = runCatching {
                withContext(Dispatchers.IO) {
                    container.noteRepository.createNote(
                        title = payload.label?.substringBeforeLast('.')?.take(120).orEmpty(),
                        body = "",
                    )
                }
            }.getOrElse { error ->
                _state.update {
                    it.copy(busy = false, error = "无法新建笔记：${error.message ?: "本地存储不可用"}。图片未被复制。")
                }
                return@launch
            }
            val result = withContext(Dispatchers.IO) {
                container.attachmentStore.importImage(note.id, payload.uri)
            }
            result.onSuccess {
                _state.update { it.copy(busy = false, createdNoteId = note.id) }
            }.onFailure { error ->
                // Remove the empty shell so a failed image does not leave a stray note behind.
                withContext(Dispatchers.IO) {
                    runCatching {
                        container.noteRepository.moveToTrash(note.id)
                        container.noteRepository.deletePermanently(note.id)
                    }
                }
                _state.update {
                    it.copy(
                        busy = false,
                        error = "无法保存图片：${error.message ?: "文件不可读或权限已失效"}。未创建笔记，也没有复制任何文件。",
                    )
                }
            }
        }
    }

    fun dismissError() {
        _state.update { it.copy(error = null) }
    }

    companion object {
        const val MAX_TEXT_LENGTH = 2_000_000
    }
}
