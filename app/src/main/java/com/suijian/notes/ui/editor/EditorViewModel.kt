package com.suijian.notes.ui.editor

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.createSavedStateHandle
import androidx.lifecycle.viewModelScope
import com.suijian.notes.AppContainer
import com.suijian.notes.data.AttachmentStore
import com.suijian.notes.data.NoteRepository
import com.suijian.notes.domain.Attachment
import com.suijian.notes.domain.Note
import com.suijian.notes.domain.Tag
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

sealed interface SaveStatus {
    data object Idle : SaveStatus
    /** Edits exist in memory but are not yet confirmed by the database. */
    data object Pending : SaveStatus
    data object Saving : SaveStatus
    data class Saved(val atEpochMillis: Long) : SaveStatus
    data class Failed(val message: String) : SaveStatus
}

data class EditorUiState(
    val noteId: String? = null,
    val title: String = "",
    val body: String = "",
    val createdAt: Long = 0,
    val updatedAt: Long = 0,
    val folderId: String? = null,
    val folderName: String? = null,
    val tags: List<Tag> = emptyList(),
    val attachments: List<Attachment> = emptyList(),
    val pinned: Boolean = false,
    val archived: Boolean = false,
    val inTrash: Boolean = false,
    val saveStatus: SaveStatus = SaveStatus.Idle,
    val loading: Boolean = true,
    val loadError: String? = null,
    val canUndo: Boolean = false,
    val canRedo: Boolean = false,
    /** Incremented when text is replaced programmatically (undo/redo/attachment insert). */
    val contentRevision: Int = 0,
    val selectionRequest: Int = 0,
    val selectionStart: Int = 0,
    val selectionEnd: Int = 0,
    val isNew: Boolean = true,
    val discarding: Boolean = false,
)

/** Snapshot for undo/redo. Cursor is stored so undo lands somewhere sensible. */
data class EditSnapshot(val title: String, val body: String, val cursor: Int)

data class EditorEvent(val message: String, val isError: Boolean = false)

/**
 * Editor state machine.
 *
 * Saving rules:
 *  - edits are debounced; leaving/backgrounding calls [flush] which writes immediately;
 *  - [SaveStatus.Saved] is only published after the repository write returns successfully;
 *  - on failure the in-memory draft stays intact and [retrySave] can resend it;
 *  - a brand-new note is not inserted until it has actual content.
 */
class EditorViewModel(
    private val repository: NoteRepository,
    private val attachmentStore: AttachmentStore,
    private val savedStateHandle: SavedStateHandle,
    private val debounceMs: Long = AppContainer.AUTOSAVE_DEBOUNCE_MS,
    private val dispatcher: CoroutineDispatcher = Dispatchers.Main.immediate,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    /** Injectable clock so undo grouping is deterministic in tests. */
    private val clock: () -> Long = System::currentTimeMillis,
) : ViewModel() {

    private val _state = MutableStateFlow(
        EditorUiState(
            noteId = savedStateHandle.get<String>(KEY_NOTE_ID),
            title = savedStateHandle.get<String>(KEY_TITLE) ?: "",
            body = savedStateHandle.get<String>(KEY_BODY) ?: "",
            isNew = savedStateHandle.get<String>(KEY_NOTE_ID) == null,
            loading = false,
            saveStatus = SaveStatus.Idle,
        ),
    )
    val state: StateFlow<EditorUiState> = _state.asStateFlow()

    private val _events = MutableSharedFlow<EditorEvent>(extraBufferCapacity = 8)
    val events: SharedFlow<EditorEvent> = _events.asSharedFlow()

    private var saveJob: Job? = null
    private val saveMutex = Mutex()
    private var dirty = false
    private var undoTarget: String? = savedStateHandle.get<String>(KEY_NOTE_ID)
    private var loadedForId: String? = null

    private val undoStack = ArrayDeque<EditSnapshot>()
    private val redoStack = ArrayDeque<EditSnapshot>()
    private var lastSnapshotAt = 0L
    private var lastEditWasDeletion = false

    init {
        val target = _state.value.noteId
        if (target != null) {
            load(target)
        } else {
            _state.update { it.copy(loading = false, isNew = true) }
        }
    }

    fun load(noteId: String, searchQuery: String? = null) {
        if (loadedForId == noteId) {
            if (!searchQuery.isNullOrBlank()) positionAtMatch(searchQuery)
            return
        }
        undoTarget = noteId
        loadInternal(noteId, searchQuery)
    }

    /** Opens the note with the caret at the first body match, or title if the title matched. */
    private fun positionAtMatch(query: String) {
        val body = _state.value.body
        val title = _state.value.title
        val bodyIndex = body.indexOf(query, ignoreCase = true)
        val titleIndex = title.indexOf(query, ignoreCase = true)
        val (start, end) = when {
            bodyIndex >= 0 -> bodyIndex to bodyIndex + query.length
            titleIndex >= 0 -> titleIndex to titleIndex + query.length
            else -> return
        }
        _state.update {
            it.copy(
                selectionRequest = it.selectionRequest + 1,
                selectionStart = start,
                selectionEnd = end,
            )
        }
    }

    private fun loadInternal(noteId: String, searchQuery: String? = null) {
        loadedForId = noteId
        _state.update { it.copy(loading = true, loadError = null, noteId = noteId, isNew = false) }
        viewModelScope.launch {
            val detail = runCatching { repository.getDetail(noteId) }
            detail.onSuccess { loaded ->
                if (loaded == null) {
                    _state.update {
                        it.copy(loading = false, loadError = "这篇笔记不存在，可能已被删除。", noteId = null, isNew = true)
                    }
                    return@onSuccess
                }
                val note = loaded.note
                _state.update {
                    it.copy(
                        noteId = note.id,
                        title = note.title,
                        body = note.body,
                        createdAt = note.createdAt,
                        updatedAt = note.updatedAt,
                        folderId = note.folderId,
                        folderName = note.folderName,
                        tags = loaded.tags,
                        attachments = loaded.attachments,
                        pinned = note.pinned,
                        archived = note.archived,
                        inTrash = note.deletedAt != null,
                        loading = false,
                        saveStatus = SaveStatus.Idle,
                        isNew = false,
                        canUndo = false,
                        canRedo = false,
                        // Signals the editor to load the persisted text without stealing focus.
                        contentRevision = it.contentRevision + 1,
                    )
                }
                val hasUnsavedDraft = savedStateHandle.get<Boolean>(KEY_DIRTY) == true
                if (hasUnsavedDraft) {
                    // Process was killed between an edit and the confirmed write. Keep the draft.
                    val draftTitle = savedStateHandle.get<String>(KEY_TITLE) ?: note.title
                    val draftBody = savedStateHandle.get<String>(KEY_BODY) ?: note.body
                    _state.update {
                        it.copy(
                            title = draftTitle,
                            body = draftBody,
                            saveStatus = SaveStatus.Pending,
                            contentRevision = it.contentRevision + 1,
                        )
                    }
                    dirty = true
                    saveJob = viewModelScope.launch(dispatcher) {
                        delay(debounceMs)
                        saveNow(showSaving = true)
                    }
                }
                if (!searchQuery.isNullOrBlank()) positionAtMatch(searchQuery)
                lastSnapshotAt = 0
                undoStack.clear()
                redoStack.clear()
            }.onFailure { error ->
                _state.update {
                    it.copy(
                        loading = false,
                        loadError = "无法读取这篇笔记：${error.readableMessage()}",
                    )
                }
            }
        }
    }

    // ------------------------------------------------------------ Editing

    fun onTitleChanged(title: String, cursor: Int = 0) {
        if (_state.value.title == title) return
        pushUndoIfNeeded(cursor)
        _state.update { it.copy(title = title) }
        markDirty()
    }

    fun onBodyChanged(body: String, cursor: Int = 0) {
        if (_state.value.body == body) return
        pushUndoIfNeeded(cursor, deleted = body.length < _state.value.body.length)
        _state.update { it.copy(body = body) }
        markDirty()
    }

    /** Called when the UI inserted text locally (e.g. attachment markdown). One undoable step. */
    fun onProgrammaticInsert(newBody: String, newCursor: Int) {
        val current = EditSnapshot(_state.value.title, _state.value.body, newCursor)
        undoStack.addLast(current)
        if (undoStack.size > MAX_UNDO) undoStack.removeFirst()
        redoStack.clear()
        lastSnapshotAt = clock()
        _state.update {
            it.copy(
                body = newBody,
                contentRevision = it.contentRevision + 1,
                selectionRequest = it.selectionRequest + 1,
                selectionStart = newCursor,
                selectionEnd = newCursor,
                canUndo = true,
                canRedo = false,
            )
        }
        markDirty()
    }

    private fun pushUndoIfNeeded(cursor: Int, deleted: Boolean = false) {
        val now = clock()
        // Group rapid typing into one step, but start a new step after a pause or when switching
        // between deleting and inserting.
        val shouldRecord = undoStack.isEmpty() ||
            now - lastSnapshotAt > UNDO_GROUP_MS ||
            deleted != lastEditWasDeletion
        if (!shouldRecord) return
        lastSnapshotAt = now
        lastEditWasDeletion = deleted
        undoStack.addLast(EditSnapshot(_state.value.title, _state.value.body, cursor))
        if (undoStack.size > MAX_UNDO) undoStack.removeFirst()
        redoStack.clear()
        _state.update { it.copy(canUndo = true, canRedo = false) }
    }

    fun undo() {
        val previous = undoStack.removeLastOrNull() ?: return
        redoStack.addLast(EditSnapshot(_state.value.title, _state.value.body, previous.cursor))
        applySnapshot(previous)
        lastSnapshotAt = 0
    }

    fun redo() {
        val next = redoStack.removeLastOrNull() ?: return
        undoStack.addLast(EditSnapshot(_state.value.title, _state.value.body, next.cursor))
        applySnapshot(next)
        lastSnapshotAt = 0
    }

    private fun applySnapshot(snapshot: EditSnapshot) {
        _state.update {
            it.copy(
                title = snapshot.title,
                body = snapshot.body,
                contentRevision = it.contentRevision + 1,
                selectionRequest = it.selectionRequest + 1,
                selectionStart = snapshot.cursor.coerceAtLeast(0),
                selectionEnd = snapshot.cursor.coerceAtLeast(0),
                canUndo = undoStack.isNotEmpty(),
                canRedo = redoStack.isNotEmpty(),
            )
        }
        markDirty()
    }

    fun canUndoNow(): Boolean = undoStack.isNotEmpty()

    // ------------------------------------------------------------ Saving

    private fun markDirty() {
        dirty = true
        savedStateHandle[KEY_TITLE] = _state.value.title
        savedStateHandle[KEY_BODY] = _state.value.body
        savedStateHandle[KEY_DIRTY] = true
        if (_state.value.saveStatus !is SaveStatus.Failed) {
            _state.update { it.copy(saveStatus = SaveStatus.Pending) }
        }
        saveJob?.cancel()
        saveJob = viewModelScope.launch(dispatcher) {
            delay(debounceMs)
            saveNow(showSaving = true)
        }
    }

    /** Writes pending content immediately and suspends until the write finished (success or failure). */
    suspend fun flush() {
        saveJob?.cancel()
        saveJob = null
        if (!dirty && !_state.value.isNew) return
        saveNow(showSaving = true)
    }

    /** Fire-and-forget flush for UI lifecycle callbacks (background, disposal). */
    fun requestFlush() {
        viewModelScope.launch(dispatcher) { flush() }
    }

    fun retrySave() {
        saveJob?.cancel()
        saveJob = viewModelScope.launch(dispatcher) { saveNow(showSaving = true) }
    }

    private suspend fun saveNow(showSaving: Boolean) {
        saveMutex.withLock {
            val snapshot = _state.value
            if (snapshot.inTrash || snapshot.discarding) return
            val hasContent = snapshot.title.isNotBlank() || snapshot.body.isNotBlank()
            if (snapshot.noteId == null && !hasContent) {
                dirty = false
                return
            }
            if (!dirty) return
            dirty = false
            if (showSaving) {
                _state.update { it.copy(saveStatus = SaveStatus.Saving) }
            }
            val result = withContext(ioDispatcher) {
                runCatchingCancellable {
                    if (snapshot.noteId == null) {
                        repository.createNote(
                            title = snapshot.title,
                            body = snapshot.body,
                            folderId = snapshot.folderId,
                        ).id
                    } else {
                        repository.updateNote(
                            id = snapshot.noteId,
                            title = snapshot.title,
                            body = snapshot.body,
                            folderId = snapshot.folderId,
                        ) ?: throw IllegalStateException("笔记已不存在")
                        snapshot.noteId
                    }
                }
            }
            result.onSuccess { id ->
                if (_state.value.noteId == null) {
                    _state.update { it.copy(noteId = id, isNew = false) }
                    savedStateHandle[KEY_NOTE_ID] = id
                }
                // Only claim success if no newer text arrived while writing.
                val latest = _state.value
                if (latest.title == snapshot.title && latest.body == snapshot.body &&
                    latest.noteId == id && latest.folderId == snapshot.folderId
                ) {
                    dirty = false
                    savedStateHandle[KEY_DIRTY] = false
                    _state.update {
                        it.copy(
                            saveStatus = SaveStatus.Saved(System.currentTimeMillis()),
                            updatedAt = System.currentTimeMillis(),
                            isNew = false,
                        )
                    }
                } else {
                    // New edits arrived during the write; keep them and schedule another save.
                    dirty = true
                    _state.update { it.copy(saveStatus = SaveStatus.Saving) }
                    saveJob?.cancel()
                    saveJob = viewModelScope.launch(dispatcher) {
                        delay(debounceMs)
                        saveNow(showSaving = true)
                    }
                }
            }.onFailure { error ->
                dirty = true
                _state.update {
                    it.copy(saveStatus = SaveStatus.Failed(saveErrorMessage(error)))
                }
            }
            savedStateHandle[KEY_TITLE] = _state.value.title
            savedStateHandle[KEY_BODY] = _state.value.body
        }
    }

    /** Flushes and reports whether the latest content is confirmed by the database. */
    suspend fun flushAndAwait(): Boolean {
        flush()
        return state.value.saveStatus !is SaveStatus.Failed
    }

    // ------------------------------------------------------------ Metadata

    fun setPinned(pinned: Boolean) {
        val noteId = _state.value.noteId ?: return
        viewModelScope.launch(ioDispatcher) {
            runCatching { repository.setPinned(noteId, pinned) }
                .onSuccess { _state.update { it.copy(pinned = pinned) } }
                .onFailure { _events.emit(EditorEvent("置顶状态保存失败：${it.readableMessage()}", true)) }
        }
    }

    /** Moves the saved note to trash; the caller navigates back afterwards. */
    suspend fun moveToTrash(): Boolean {
        val noteId = _state.value.noteId ?: return false
        saveJob?.cancel()
        return runCatching { repository.moveToTrash(noteId) }.isSuccess
    }

    fun setArchived(archived: Boolean) {
        val noteId = _state.value.noteId ?: return
        viewModelScope.launch {
            flush()
            runCatching { repository.setArchived(noteId, archived) }
                .onSuccess { _state.update { it.copy(archived = archived) } }
                .onFailure { _events.emit(EditorEvent("归档状态保存失败：${it.readableMessage()}", true)) }
        }
    }

    fun setFolder(folderId: String?, folderName: String?) {
        _state.update { it.copy(folderId = folderId, folderName = folderName) }
        markDirty()
    }

    fun addTag(rawName: String) {
        val noteId = _state.value.noteId
        if (noteId == null) {
            _events.tryEmit(EditorEvent("请先输入内容，笔记保存后再添加标签"))
            return
        }
        viewModelScope.launch(ioDispatcher) {
            repository.addTagToNote(noteId, rawName)
                .onSuccess { tag ->
                    _state.update { current ->
                        if (current.tags.any { it.id == tag.id }) current
                        else current.copy(tags = (current.tags + tag).sortedBy { it.name.lowercase() })
                    }
                }
                .onFailure { _events.emit(EditorEvent("添加标签失败：${it.readableMessage()}", true)) }
        }
    }

    /** Deletes the tag globally; notes keep their content. */
    fun deleteTag(tagId: String) {
        val noteId = _state.value.noteId
        viewModelScope.launch(ioDispatcher) {
            runCatching { repository.deleteTag(tagId) }
                .onSuccess {
                    _state.update { s -> s.copy(tags = s.tags.filterNot { it.id == tagId }) }
                    _events.emit(EditorEvent("标签已删除，笔记内容不受影响"))
                }
                .onFailure { _events.emit(EditorEvent("删除标签失败：${it.readableMessage()}", true)) }
        }
    }

    fun removeTag(tagId: String) {
        val noteId = _state.value.noteId ?: return
        viewModelScope.launch(ioDispatcher) {
            runCatching { repository.removeTagFromNote(noteId, tagId) }
                .onSuccess { _state.update { s -> s.copy(tags = s.tags.filterNot { it.id == tagId }) } }
                .onFailure { _events.emit(EditorEvent("移除标签失败：${it.readableMessage()}", true)) }
        }
    }

    // ------------------------------------------------------------ Attachments

    fun addAttachment(uri: android.net.Uri) {
        viewModelScope.launch {
            flush()
            val noteId = _state.value.noteId
            if (noteId == null) {
                _events.emit(EditorEvent("请先输入标题或正文，再添加图片", true))
                return@launch
            }
            val result = attachmentStore.importImage(noteId, uri)
            result.onSuccess { attachment ->
                _state.update { it.copy(attachments = it.attachments + attachment) }
                _events.emit(EditorEvent("图片已保存到笔记"))
            }.onFailure { error ->
                _events.emit(EditorEvent(error.readableMessage(), true))
            }
        }
    }

    fun removeAttachment(attachmentId: String) {
        viewModelScope.launch(ioDispatcher) {
            runCatching { attachmentStore.deleteAttachment(attachmentId) }
                .onSuccess {
                    _state.update { s -> s.copy(attachments = s.attachments.filterNot { it.id == attachmentId }) }
                }
                .onFailure { _events.emit(EditorEvent("删除图片失败：${it.readableMessage()}", true)) }
        }
    }

    fun attachmentFile(attachment: Attachment) = attachmentStore.fileFor(attachment)

    // ------------------------------------------------------------ Discard

    /** True when there is no content to preserve; the caller can leave without creating a record. */
    fun isEmpty() = _state.value.title.isBlank() && _state.value.body.isBlank()

    companion object {
        fun factory(container: AppContainer): androidx.lifecycle.ViewModelProvider.Factory =
            object : androidx.lifecycle.ViewModelProvider.Factory {
                @Suppress("UNCHECKED_CAST")
                override fun <T : ViewModel> create(
                    modelClass: Class<T>,
                    extras: androidx.lifecycle.viewmodel.CreationExtras,
                ): T {
                    val savedState = extras.createSavedStateHandle()
                    return EditorViewModel(
                        repository = container.noteRepository,
                        attachmentStore = container.attachmentStore,
                        savedStateHandle = savedState,
                    ) as T
                }
            }
    }
}

/** Like runCatching, but never swallows coroutine cancellation. */
private inline fun <T> runCatchingCancellable(block: () -> T): Result<T> =
    try {
        Result.success(block())
    } catch (e: kotlinx.coroutines.CancellationException) {
        throw e
    } catch (e: Throwable) {
        Result.failure(e)
    }

private fun Throwable.readableMessage(): String = when (this) {
    is java.io.IOException -> message ?: "存储写入失败"
    is IllegalArgumentException, is IllegalStateException -> message ?: "操作未完成"
    else -> "操作未完成（${this.javaClass.simpleName}）"
}

private fun saveErrorMessage(error: Throwable): String =
    "保存失败：${error.readableMessage()}。草稿仍保留在编辑器中，可点击重试。"

private const val MAX_UNDO = 100
private const val UNDO_GROUP_MS = 700
private const val KEY_NOTE_ID = "editor.noteId"
private const val KEY_TITLE = "editor.title"
private const val KEY_BODY = "editor.body"
private const val KEY_DIRTY = "editor.dirty"
