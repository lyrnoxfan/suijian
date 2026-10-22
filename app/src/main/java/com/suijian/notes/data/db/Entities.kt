package com.suijian.notes.data.db

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

/**
 * A note. Timestamps are UTC epoch milliseconds; formatting happens at display time.
 *
 * `deletedAt` doubles as the trash marker: null means live, non-null means in trash.
 * `originalFolderId` remembers where to restore a trashed note if its folder is gone.
 */
@Entity(
    tableName = "notes",
    indices = [
        Index("folderId"),
        Index("updatedAt"),
        Index("deletedAt"),
        Index("pinned"),
    ],
    foreignKeys = [
        ForeignKey(
            entity = FolderEntity::class,
            parentColumns = ["id"],
            childColumns = ["folderId"],
            onDelete = ForeignKey.SET_NULL,
        ),
    ],
)
data class NoteEntity(
    @PrimaryKey val id: String,
    val title: String,
    val body: String,
    val createdAt: Long,
    val updatedAt: Long,
    val folderId: String?,
    val originalFolderId: String? = null,
    val pinned: Boolean = false,
    val archived: Boolean = false,
    val deletedAt: Long? = null,
)

@Entity(
    tableName = "folders",
    indices = [Index(value = ["name"], unique = true)],
)
data class FolderEntity(
    @PrimaryKey val id: String,
    val name: String,
    val createdAt: Long,
    val sortOrder: Int = 0,
)

@Entity(
    tableName = "tags",
    indices = [Index(value = ["name"], unique = true)],
)
data class TagEntity(
    @PrimaryKey val id: String,
    val name: String,
    val createdAt: Long,
)

@Entity(
    tableName = "note_tags",
    primaryKeys = ["noteId", "tagId"],
    indices = [Index("tagId"), Index("noteId")],
    foreignKeys = [
        ForeignKey(
            entity = NoteEntity::class,
            parentColumns = ["id"],
            childColumns = ["noteId"],
            onDelete = ForeignKey.CASCADE,
        ),
        ForeignKey(
            entity = TagEntity::class,
            parentColumns = ["id"],
            childColumns = ["tagId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
)
data class NoteTagCrossRef(
    val noteId: String,
    val tagId: String,
)

@Entity(
    tableName = "attachments",
    indices = [Index("noteId"), Index(value = ["noteId", "sha256"])],
    foreignKeys = [
        ForeignKey(
            entity = NoteEntity::class,
            parentColumns = ["id"],
            childColumns = ["noteId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
)
data class AttachmentEntity(
    @PrimaryKey val id: String,
    val noteId: String,
    /** File name relative to the app-private attachments directory. */
    val fileName: String,
    val mimeType: String,
    val sizeBytes: Long,
    val sha256: String,
    val createdAt: Long,
)
