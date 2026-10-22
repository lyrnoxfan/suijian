package com.suijian.notes.domain

/** Plain domain models used by UI and business logic; intentionally free of Room annotations. */

data class Note(
    val id: String,
    val title: String,
    val body: String,
    val createdAt: Long,
    val updatedAt: Long,
    val folderId: String?,
    val pinned: Boolean = false,
    val archived: Boolean = false,
    val deletedAt: Long? = null,
    val folderName: String? = null,
)

val Note.displayTitle: String
    get() = title.trim().ifEmpty { "无标题" }

data class Folder(
    val id: String,
    val name: String,
    val createdAt: Long,
)

data class Tag(
    val id: String,
    val name: String,
    val createdAt: Long,
)

data class Attachment(
    val id: String,
    val noteId: String,
    val fileName: String,
    val mimeType: String,
    val sizeBytes: Long,
    val sha256: String,
    val createdAt: Long,
)

/** A note plus its related tags; used by the editor and detail views. */
data class NoteDetail(
    val note: Note,
    val tags: List<Tag>,
    val attachments: List<Attachment>,
)

enum class NoteFilter { ALL, ARCHIVED, TRASH }

enum class SortOrder(val wireValue: String) {
    UPDATED_DESC("updated"),
    CREATED_DESC("created"),
    TITLE_ASC("title"),
    ;

    companion object {
        fun fromWire(value: String?): SortOrder =
            entries.firstOrNull { it.wireValue == value } ?: UPDATED_DESC
    }
}

enum class ThemeMode { SYSTEM, LIGHT, DARK }

data class AppSettings(
    val themeMode: ThemeMode = ThemeMode.SYSTEM,
    val editorFontSizeSp: Float = 16f,
    val defaultFilter: NoteFilter = NoteFilter.ALL,
    val defaultSort: SortOrder = SortOrder.UPDATED_DESC,
)
