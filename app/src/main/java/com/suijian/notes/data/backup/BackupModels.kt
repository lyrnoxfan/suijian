package com.suijian.notes.data.backup

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * On-disk backup format, version 1.
 *
 * suijian-backup.zip
 * ├── manifest.json      format/version, export time, counts, per-file SHA-256
 * ├── data.json          folders, tags, notes, note-tag links, attachment metadata
 * └── attachments/...    image bytes, names are opaque UUIDs
 *
 * The manifest checksum covers data.json so silent corruption is detected before any DB write.
 */
const val BACKUP_FORMAT_VERSION = 1
const val MANIFEST_ENTRY = "manifest.json"
const val DATA_ENTRY = "data.json"
const val ATTACHMENT_PREFIX = "attachments/"

@Serializable
data class BackupManifest(
    @SerialName("format") val format: String = "suijian-backup",
    @SerialName("formatVersion") val formatVersion: Int,
    @SerialName("appVersion") val appVersion: String,
    @SerialName("exportedAtEpochMillis") val exportedAtEpochMillis: Long,
    @SerialName("counts") val counts: BackupCounts,
    @SerialName("dataSha256") val dataSha256: String,
    @SerialName("attachments") val attachments: List<BackupAttachmentEntry> = emptyList(),
)

@Serializable
data class BackupCounts(
    val notes: Int,
    val folders: Int,
    val tags: Int,
    val attachments: Int,
)

@Serializable
data class BackupAttachmentEntry(
    /** ZIP entry path, always under attachments/. */
    val path: String,
    val mimeType: String,
    val sizeBytes: Long,
    val sha256: String,
)

@Serializable
data class BackupData(
    @SerialName("schema") val schema: String = "suijian-data",
    @SerialName("formatVersion") val formatVersion: Int = BACKUP_FORMAT_VERSION,
    val folders: List<BackupFolder> = emptyList(),
    val tags: List<BackupTag> = emptyList(),
    val notes: List<BackupNote> = emptyList(),
    val noteTags: List<BackupNoteTag> = emptyList(),
    val attachments: List<BackupAttachment> = emptyList(),
)

@Serializable
data class BackupFolder(
    val id: String,
    val name: String,
    val createdAt: Long,
    val sortOrder: Int = 0,
)

@Serializable
data class BackupTag(
    val id: String,
    val name: String,
    val createdAt: Long,
)

@Serializable
data class BackupNote(
    val id: String,
    val title: String,
    val body: String,
    val createdAt: Long,
    val updatedAt: Long,
    val folderId: String? = null,
    val originalFolderId: String? = null,
    val pinned: Boolean = false,
    val archived: Boolean = false,
    val deletedAt: Long? = null,
)

@Serializable
data class BackupNoteTag(
    val noteId: String,
    val tagId: String,
)

@Serializable
data class BackupAttachment(
    val id: String,
    val noteId: String,
    /** Entry path inside the ZIP; validated to start with attachments/. */
    val path: String,
    val mimeType: String,
    val sizeBytes: Long,
    val sha256: String,
    val createdAt: Long,
)

data class BackupPreview(
    val formatVersion: Int,
    val exportedAtEpochMillis: Long,
    val appVersion: String,
    val noteCount: Int,
    val folderCount: Int,
    val tagCount: Int,
    val attachmentCount: Int,
    /** Notes whose IDs already exist locally; skipped by default. */
    val duplicateNoteCount: Int,
    val duplicateFolderCount: Int,
    val duplicateTagCount: Int,
    val totalBytes: Long,
)

data class ImportSummary(
    val addedNotes: Int,
    val skippedNotes: Int,
    val copiedNotes: Int,
    val addedFolders: Int,
    val addedTags: Int,
    val addedAttachments: Int,
    val failed: Int = 0,
) {
    val totalImportedNotes: Int get() = addedNotes + copiedNotes
}

enum class ImportMode {
    /** Existing IDs are left untouched and counted as skipped. */
    SKIP_DUPLICATES,

    /** Every note gets a fresh ID; existing data is never modified. */
    IMPORT_AS_COPY,
}

class BackupException(message: String, cause: Throwable? = null) : Exception(message, cause)

object ZipSafety {
    const val MAX_ENTRIES = 10_000
    const val MAX_ENTRY_BYTES = 50L * 1024 * 1024
    const val MAX_TOTAL_BYTES = 512L * 1024 * 1024
    const val MAX_ZIP_BYTES = 512L * 1024 * 1024
    const val MAX_NOTES = 50_000
    const val MAX_JSON_BYTES = 100L * 1024 * 1024

    /** Rejects absolute paths, traversal, drive letters, backslashes and control characters. */
    fun requireSafeEntryName(name: String) {
        if (name.isBlank()) throw BackupException("备份包含空文件名")
        if (name.startsWith("/") || name.startsWith("\\")) throw BackupException("备份包含绝对路径，已拒绝导入")
        if (name.contains('\u0000') || name.any { it.code < 0x20 }) throw BackupException("备份包含非法文件名")
        if (name.contains('\\')) throw BackupException("备份包含非法路径分隔符")
        if (Regex("^[A-Za-z]:").containsMatchIn(name)) throw BackupException("备份包含盘符路径，已拒绝导入")
        val parts = name.split('/')
        if (parts.any { it == ".." || it == "." || it.isEmpty() }) {
            throw BackupException("备份包含路径穿越，已拒绝导入")
        }
    }
}
