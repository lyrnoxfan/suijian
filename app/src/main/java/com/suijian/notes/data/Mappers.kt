package com.suijian.notes.data

import com.suijian.notes.data.db.AttachmentEntity
import com.suijian.notes.data.db.FolderEntity
import com.suijian.notes.data.db.NoteEntity
import com.suijian.notes.data.db.NoteListRow
import com.suijian.notes.data.db.TagEntity
import com.suijian.notes.domain.Attachment
import com.suijian.notes.domain.Folder
import com.suijian.notes.domain.Note
import com.suijian.notes.domain.Tag

fun NoteEntity.toDomain(folderName: String? = null) = Note(
    id = id,
    title = title,
    body = body,
    createdAt = createdAt,
    updatedAt = updatedAt,
    folderId = folderId,
    pinned = pinned,
    archived = archived,
    deletedAt = deletedAt,
    folderName = folderName,
)

fun NoteListRow.toDomain() = Note(
    id = id,
    title = title,
    body = body,
    createdAt = createdAt,
    updatedAt = updatedAt,
    folderId = folderId,
    pinned = pinned,
    archived = archived,
    deletedAt = deletedAt,
    folderName = folderName,
)

fun FolderEntity.toDomain() = Folder(id = id, name = name, createdAt = createdAt)

fun TagEntity.toDomain() = Tag(id = id, name = name, createdAt = createdAt)

fun AttachmentEntity.toDomain() = Attachment(
    id = id,
    noteId = noteId,
    fileName = fileName,
    mimeType = mimeType,
    sizeBytes = sizeBytes,
    sha256 = sha256,
    createdAt = createdAt,
)
