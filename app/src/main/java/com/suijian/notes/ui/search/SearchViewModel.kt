package com.suijian.notes.ui.search

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.suijian.notes.data.NoteRepository
import com.suijian.notes.domain.Note
import com.suijian.notes.domain.Tag
import com.suijian.notes.domain.markdown.MarkdownParser
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class SearchResult(
    val note: Note,
    val matchedFolder: String?,
    val matchedTags: List<Tag>,
) {
    fun locationLabel(): String = when {
        matchedFolder != null && matchedTags.isNotEmpty() -> "文件夹、标签匹配"
        matchedFolder != null -> "文件夹匹配"
        matchedTags.isNotEmpty() -> "标签匹配"
        else -> "标题或正文匹配"
    }

    /** A snippet around the first body match, or the start of the body. */
    fun snippet(query: String): String {
        val plain = MarkdownParser.toPlainText(note.body)
        if (plain.isBlank()) return ""
        val index = if (query.isNotBlank()) plain.indexOf(query, ignoreCase = true) else -1
        if (index < 0) return plain.take(120)
        val start = (index - 40).coerceAtLeast(0)
        val end = (index + query.length + 80).coerceAtMost(plain.length)
        return (if (start > 0) "…" else "") + plain.substring(start, end).trim() + if (end < plain.length) "…" else ""
    }
}

data class SearchUiState(
    val query: String = "",
    val results: List<SearchResult> = emptyList(),
    val searching: Boolean = false,
    val error: String? = null,
)

@OptIn(ExperimentalCoroutinesApi::class, FlowPreview::class)
class SearchViewModel(
    private val repository: NoteRepository,
    private val debounceMs: Long = 300,
) : ViewModel() {

    private val _state = MutableStateFlow(SearchUiState())
    val state: StateFlow<SearchUiState> = _state.asStateFlow()

    private val queryFlow = MutableStateFlow("")
    private var currentJobVersion = 0

    init {
        queryFlow
            .debounce(debounceMs)
            .distinctUntilChanged()
            .onEach { query -> runSearch(query) }
            .launchIn(viewModelScope)
    }

    fun onQueryChanged(query: String) {
        queryFlow.value = query
        _state.update { it.copy(query = query, searching = query.isNotBlank(), error = null) }
        if (query.isBlank()) {
            _state.update { it.copy(results = emptyList(), searching = false) }
        }
    }

    fun clear() {
        queryFlow.value = ""
        _state.update { SearchUiState() }
    }

    fun retry() {
        val query = _state.value.query
        if (query.isNotBlank()) {
            _state.update { it.copy(searching = true, error = null) }
            viewModelScope.launch { runSearch(query) }
        }
    }

    private suspend fun runSearch(query: String) {
        val trimmed = query.trim()
        if (trimmed.isEmpty()) {
            _state.update { it.copy(results = emptyList(), searching = false) }
            return
        }
        val version = ++currentJobVersion
        val result = runCatching {
            repository.search(trimmed).map { note ->
                val tags = runCatching { repository.getTagNames(note.id) }.getOrDefault(emptyList())
                val matchedTags = tags.filter { it.name.contains(trimmed, ignoreCase = true) }
                val matchedFolder = note.folderName?.takeIf { it.contains(trimmed, ignoreCase = true) }
                SearchResult(note = note, matchedFolder = matchedFolder, matchedTags = matchedTags)
            }
        }
        if (version != currentJobVersion) return
        result.onSuccess { results ->
            _state.update { it.copy(results = results, searching = false, error = null) }
        }.onFailure { error ->
            _state.update {
                it.copy(
                    searching = false,
                    results = emptyList(),
                    error = "搜索失败：${error.message ?: "本地数据库暂时不可用"}。请稍后重试。",
                )
            }
        }
    }
}
