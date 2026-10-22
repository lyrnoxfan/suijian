package com.suijian.notes.ui.home

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.suijian.notes.data.NoteRepository
import com.suijian.notes.data.SettingsRepository
import com.suijian.notes.domain.Folder
import com.suijian.notes.domain.Note
import com.suijian.notes.domain.NoteFilter
import com.suijian.notes.domain.SortOrder
import com.suijian.notes.domain.Tag
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class HomeUiState(
    val notes: List<Note> = emptyList(),
    val folders: List<Folder> = emptyList(),
    val tagsByNote: Map<String, List<Tag>> = emptyMap(),
    val tags: List<Tag> = emptyList(),
    val filter: NoteFilter = NoteFilter.ALL,
    val folderId: String? = null,
    val tagId: String? = null,
    val sort: SortOrder = SortOrder.UPDATED_DESC,
    val loading: Boolean = true,
    val error: String? = null,
    val searchQuery: String = "",
    val searching: Boolean = false,
    val searchResults: List<Note> = emptyList(),
    val searchError: String? = null,
    val defaultFilter: NoteFilter = NoteFilter.ALL,
) {
    val isSearching: Boolean get() = searchQuery.isNotBlank()
    val visibleNotes: List<Note> get() = if (isSearching) searchResults else notes
    val selectedFolder: Folder? get() = folders.firstOrNull { it.id == folderId }
    val selectedTag: Tag? get() = tags.firstOrNull { it.id == tagId }
    val activeFilterCount: Int get() = listOfNotNull(folderId, tagId).size
}

data class HomeEvent(val message: String, val undoAction: HomeUndo? = null)

sealed interface HomeUndo {
    data class RestoreNote(val noteId: String) : HomeUndo
}

@OptIn(ExperimentalCoroutinesApi::class, FlowPreview::class)
class HomeViewModel(
    private val repository: NoteRepository,
    private val settingsRepository: SettingsRepository,
    private val attachmentStore: com.suijian.notes.data.AttachmentStore? = null,
    searchDebounceMs: Long = 300,
) : ViewModel() {

    private val _uiState = MutableStateFlow(HomeUiState())
    val uiState: StateFlow<HomeUiState> = _uiState.asStateFlow()

    private val _events = MutableSharedFlow<HomeEvent>(extraBufferCapacity = 8)
    val events: SharedFlow<HomeEvent> = _events.asSharedFlow()

    private val _retryTrigger = MutableStateFlow(0)
    private val searchQuery = MutableStateFlow("")
    private val searchResultsState = MutableStateFlow<SearchResultState>(SearchResultState.Loading)

    private sealed interface SearchResultState {
        data object Loading : SearchResultState
        data class Loaded(val notes: List<Note>) : SearchResultState
        data class Failed(val message: String) : SearchResultState
    }

    private val defaults = settingsRepository.settings
        .map { it.defaultFilter to it.defaultSort }
        .distinctUntilChanged()

    private var defaultsApplied = false

    init {
        viewModelScope.launch {
            defaults.collect { (filter, sort) ->
                _uiState.update { current ->
                    if (!defaultsApplied) {
                        // First emission: adopt saved defaults. Later preference changes must not
                        // yank the list out from under the user mid-session.
                        defaultsApplied = true
                        current.copy(defaultFilter = filter, filter = filter, sort = sort)
                    } else {
                        current.copy(defaultFilter = filter)
                    }
                }
            }
        }

        viewModelScope.launch {
            repository.observeFolders().collect { folders ->
                _uiState.update { state ->
                    val validFolder = state.folderId?.takeIf { id -> folders.any { it.id == id } }
                    state.copy(folders = folders, folderId = validFolder)
                }
            }
        }

        viewModelScope.launch {
            repository.observeTagsByNote().collect { map ->
                _uiState.update { it.copy(tagsByNote = map) }
            }
        }

        viewModelScope.launch {
            repository.observeTags().collect { tags ->
                _uiState.update { state ->
                    val validTag = state.tagId?.takeIf { id -> tags.any { it.id == id } }
                    state.copy(tags = tags, tagId = validTag)
                }
            }
        }

        viewModelScope.launch {
            _uiState
                .map { FilterKey(it.filter, it.folderId, it.tagId, it.sort, _retryTrigger.value) }
                .distinctUntilChanged()
                .flatMapLatest { key ->
                    repository.observeNotes(key.filter, key.folderId, key.tagId, key.sort)
                        .map { notes -> Result.success(notes) as Result<List<Note>> }
                        .catch { emit(Result.failure(it)) }
                }
                .collect { result ->
                    result.onSuccess { notes ->
                        _uiState.update { it.copy(notes = notes, loading = false, error = null) }
                    }.onFailure { error ->
                        _uiState.update {
                            it.copy(
                                loading = false,
                                error = "无法读取笔记：${error.message ?: "本地数据库暂时不可用"}。请点击重试。",
                            )
                        }
                    }
                }
        }

        viewModelScope.launch {
            searchQuery
                .debounce(searchDebounceMs)
                .distinctUntilChanged()
                .collect { query ->
                    if (query.isBlank()) {
                        searchResultsState.value = SearchResultState.Loaded(emptyList())
                        return@collect
                    }
                    runCatching { repository.search(query) }
                        .onSuccess { searchResultsState.value = SearchResultState.Loaded(it) }
                        .onFailure {
                            searchResultsState.value = SearchResultState.Failed(
                                "搜索暂时失败：${it.message ?: "本地数据库不可用"}",
                            )
                        }
                }
        }

        viewModelScope.launch {
            combine(searchQuery, searchResultsState) { q, result -> q to result }
                .collect { (query, result) ->
                    _uiState.update { state ->
                        when {
                            query.isBlank() -> state.copy(
                                searching = false,
                                searchResults = emptyList(),
                                searchQuery = "",
                                searchError = null,
                            )
                            result is SearchResultState.Loading -> state.copy(
                                searchQuery = query,
                                searching = true,
                                searchError = null,
                            )
                            result is SearchResultState.Loaded -> state.copy(
                                searchQuery = query,
                                searching = false,
                                searchResults = result.notes,
                                searchError = null,
                            )
                            result is SearchResultState.Failed -> state.copy(
                                searchQuery = query,
                                searching = false,
                                searchResults = emptyList(),
                                searchError = result.message,
                            )
                            else -> state
                        }
                    }
                }
        }
    }

    private data class FilterKey(
        val filter: NoteFilter,
        val folderId: String?,
        val tagId: String?,
        val sort: SortOrder,
        val retry: Int,
    )

    fun setFilter(filter: NoteFilter) {
        _uiState.update { it.copy(filter = filter, loading = true) }
    }

    fun setFolder(folderId: String?) {
        _uiState.update { it.copy(folderId = folderId, loading = true) }
    }

    fun setTag(tagId: String?) {
        _uiState.update { it.copy(tagId = tagId, loading = true) }
    }

    fun setSort(sort: SortOrder) {
        _uiState.update { it.copy(sort = sort) }
        viewModelScope.launch { settingsRepository.setDefaultSort(sort) }
    }

    fun setSearchQuery(query: String) {
        searchQuery.value = query
        if (query.isNotBlank()) {
            searchResultsState.value = SearchResultState.Loading
            _uiState.update { it.copy(searchQuery = query, searching = true) }
        }
    }

    fun clearSearch() {
        searchQuery.value = ""
        searchResultsState.value = SearchResultState.Loaded(emptyList())
        _uiState.update { it.copy(searchQuery = "", searchResults = emptyList(), searching = false) }
    }

    fun retry() {
        _uiState.update { it.copy(loading = true, error = null, sort = it.sort) }
        _retryTrigger.update { it + 1 }
    }

    fun togglePinned(note: Note) {
        viewModelScope.launch {
            runCatching { repository.setPinned(note.id, !note.pinned) }
                .onFailure { _events.emit(HomeEvent("更新置顶状态失败：${it.message ?: "请重试"}")) }
        }
    }

    fun archive(note: Note) {
        viewModelScope.launch {
            runCatching { repository.setArchived(note.id, !note.archived) }
                .onSuccess {
                    _events.emit(HomeEvent(if (note.archived) "已取消归档" else "已归档，可在「已归档」中找到"))
                }
                .onFailure { _events.emit(HomeEvent("归档失败：${it.message ?: "请重试"}")) }
        }
    }

    fun moveToTrash(note: Note) {
        viewModelScope.launch {
            runCatching { repository.moveToTrash(note.id) }
                .onSuccess {
                    _events.emit(
                        HomeEvent(
                            message = "已移到回收站",
                            undoAction = HomeUndo.RestoreNote(note.id),
                        ),
                    )
                }
                .onFailure { _events.emit(HomeEvent("删除失败：${it.message ?: "请重试"}")) }
        }
    }

    fun restore(note: Note) {
        viewModelScope.launch {
            runCatching { repository.restoreFromTrash(note.id) }
                .onSuccess { restored ->
                    _events.emit(HomeEvent(if (restored) "已恢复笔记" else "恢复失败：笔记不存在"))
                }
                .onFailure { _events.emit(HomeEvent("恢复失败：${it.message ?: "请重试"}")) }
        }
    }

    fun undo(action: HomeUndo) {
        when (action) {
            is HomeUndo.RestoreNote -> viewModelScope.launch {
                runCatching { repository.restoreFromTrash(action.noteId) }
                    .onSuccess { _events.emit(HomeEvent(if (it) "已撤销删除" else "撤销失败：笔记不存在")) }
                    .onFailure { _events.emit(HomeEvent("撤销失败：${it.message ?: "请重试"}")) }
            }
        }
    }

    fun permanentlyDelete(note: Note) {
        viewModelScope.launch {
            runCatching {
                val files = attachmentStore?.getForNote(note.id)?.map { it.fileName }.orEmpty()
                repository.deletePermanently(note.id).also { deleted ->
                    // Files are removed only after the database confirms the permanent deletion,
                    // and only if no remaining attachment row references them.
                    if (deleted) attachmentStore?.deleteFilesIfUnreferenced(files)
                }
            }
                .onSuccess { deleted ->
                    _events.emit(HomeEvent(if (deleted) "已永久删除" else "删除失败：笔记不在回收站"))
                }
                .onFailure { _events.emit(HomeEvent("永久删除失败：${it.message ?: "请重试"}")) }
        }
    }

    fun createFolder(name: String) {
        viewModelScope.launch {
            repository.createFolder(name)
                .onSuccess { _events.emit(HomeEvent("已创建文件夹「${it.name}」")) }
                .onFailure { _events.emit(HomeEvent(it.message ?: "创建文件夹失败")) }
        }
    }

    fun renameFolder(folder: Folder, name: String) {
        viewModelScope.launch {
            repository.renameFolder(folder.id, name)
                .onSuccess { _events.emit(HomeEvent("文件夹已重命名")) }
                .onFailure { _events.emit(HomeEvent(it.message ?: "重命名失败")) }
        }
    }

    fun deleteFolder(folder: Folder, alsoTrashNotes: Boolean) {
        viewModelScope.launch {
            runCatching {
                if (alsoTrashNotes) repository.deleteFolderAndTrashNotes(folder.id)
                else repository.deleteFolderKeepingNotes(folder.id)
            }.onSuccess {
                if (_uiState.value.folderId == folder.id) {
                    _uiState.update { it.copy(folderId = null) }
                }
                _events.emit(
                    HomeEvent(if (alsoTrashNotes) "文件夹及其中笔记已移到回收站" else "文件夹已删除，笔记已保留在「全部笔记」"),
                )
            }.onFailure {
                _events.emit(HomeEvent("删除文件夹失败：${it.message ?: "请重试"}"))
            }
        }
    }

    suspend fun countNotesInFolder(folderId: String): Int = repository.countLiveNotesInFolder(folderId)
}
