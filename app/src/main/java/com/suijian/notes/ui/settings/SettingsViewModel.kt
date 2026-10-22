package com.suijian.notes.ui.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.suijian.notes.data.SettingsRepository
import com.suijian.notes.domain.AppSettings
import com.suijian.notes.domain.NoteFilter
import com.suijian.notes.domain.SortOrder
import com.suijian.notes.domain.ThemeMode
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class SettingsViewModel(private val repository: SettingsRepository) : ViewModel() {

    val settings: StateFlow<AppSettings> = repository.settings.stateIn(
        viewModelScope,
        SharingStarted.WhileSubscribed(5_000),
        AppSettings(),
    )

    fun setTheme(mode: ThemeMode) = viewModelScope.launch { repository.setThemeMode(mode) }

    fun setFontSize(sp: Float) = viewModelScope.launch { repository.setEditorFontSize(sp) }

    fun setDefaultFilter(filter: NoteFilter) = viewModelScope.launch { repository.setDefaultFilter(filter) }

    fun setDefaultSort(sort: SortOrder) = viewModelScope.launch { repository.setDefaultSort(sort) }
}
