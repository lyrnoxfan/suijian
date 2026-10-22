package com.suijian.notes.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.suijian.notes.domain.AppSettings
import com.suijian.notes.domain.NoteFilter
import com.suijian.notes.domain.SortOrder
import com.suijian.notes.domain.ThemeMode
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.settingsDataStore: DataStore<Preferences> by preferencesDataStore(name = "suijian_settings")

open class SettingsRepository(private val context: Context) {

    private object Keys {
        val theme = stringPreferencesKey("theme_mode")
        val fontSize = floatPreferencesKey("editor_font_size_sp")
        val defaultFilter = stringPreferencesKey("default_filter")
        val defaultSort = stringPreferencesKey("default_sort")
    }

    open val settings: Flow<AppSettings> = context.settingsDataStore.data.map { prefs ->
        AppSettings(
            themeMode = prefs[Keys.theme]?.let { raw -> ThemeMode.entries.firstOrNull { it.name == raw } }
                ?: ThemeMode.SYSTEM,
            editorFontSizeSp = (prefs[Keys.fontSize] ?: DEFAULT_FONT_SIZE).coerceIn(MIN_FONT_SIZE, MAX_FONT_SIZE),
            defaultFilter = prefs[Keys.defaultFilter]?.let { raw -> NoteFilter.entries.firstOrNull { it.name == raw } }
                ?: NoteFilter.ALL,
            defaultSort = SortOrder.fromWire(prefs[Keys.defaultSort]),
        )
    }

    suspend fun setThemeMode(mode: ThemeMode) {
        context.settingsDataStore.edit { it[Keys.theme] = mode.name }
    }

    suspend fun setEditorFontSize(sp: Float) {
        context.settingsDataStore.edit { it[Keys.fontSize] = sp.coerceIn(MIN_FONT_SIZE, MAX_FONT_SIZE) }
    }

    suspend fun setDefaultFilter(filter: NoteFilter) {
        context.settingsDataStore.edit { it[Keys.defaultFilter] = filter.name }
    }

    suspend fun setDefaultSort(sort: SortOrder) {
        context.settingsDataStore.edit { it[Keys.defaultSort] = sort.wireValue }
    }

    companion object {
        const val MIN_FONT_SIZE = 13f
        const val MAX_FONT_SIZE = 24f
        const val DEFAULT_FONT_SIZE = 16f
        val FONT_STEPS = listOf(13f, 14f, 15f, 16f, 18f, 20f, 22f, 24f)
    }
}
