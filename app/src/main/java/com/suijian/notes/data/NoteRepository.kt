package com.suijian.notes.data

import androidx.room.withTransaction
import com.suijian.notes.data.db.AppDatabase
import com.suijian.notes.data.db.FolderEntity
import com.suijian.notes.data.db.NoteEntity
import com.suijian.notes.data.db.NoteTagCrossRef
import com.suijian.notes.data.db.TagEntity
import com.suijian.notes.domain.Folder
import com.suijian.notes.domain.Note
import com.suijian.notes.domain.NoteDetail
import com.suijian.notes.domain.NoteFilter
import com.suijian.notes.domain.SortOrder
import com.suijian.notes.domain.Tag
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import java.util.UUID

open class NoteRepository(private val db: AppDatabase) {

    private val noteDao = db.noteDao()
    private val folderDao = db.folderDao()
    private val tagDao = db.tagDao()

    fun observeNotes(
        filter: NoteFilter,
        folderId: String?,
        tagId: String?,
        sort: SortOrder,
    ): Flow<List<Note>> = when (filter) {
        NoteFilter.TRASH -> noteDao.observeTrash().map { rows -> rows.map { it.toDomain() } }
        NoteFilter.ARCHIVED -> noteDao.observeList(true, folderId, tagId, sort.wireValue)
            .map { rows -> rows.map { it.toDomain() } }
        NoteFilter.ALL -> noteDao.observeList(false, folderId, tagId, sort.wireValue)
            .map { rows -> rows.map { it.toDomain() } }
    }

    fun observeFolders(): Flow<List<Folder>> = folderDao.observeAll().map { list -> list.map { it.toDomain() } }

    fun observeTags(): Flow<List<Tag>> = tagDao.observeAll().map { list -> list.map { it.toDomain() } }

    /** Tags grouped by note, for showing the first few on list rows. */
    fun observeTagsByNote(): Flow<Map<String, List<Tag>>> =
        tagDao.observeAllLinksWithNames().map { rows ->
            rows.groupBy { it.noteId }.mapValues { (_, values) ->
                values.map { Tag(it.tagId, it.tagName, 0) }
            }
        }

    fun observeDetail(noteId: String): Flow<NoteDetail?> =
        combine(
            noteDao.observeById(noteId),
            tagDao.observeTagsForNote(noteId),
            db.attachmentDao().observeForNote(noteId),
        ) { note, tags, attachments ->
            if (note == null) return@combine null
            val folderName = note.folderId?.let { folderDao.getById(it)?.name }
            NoteDetail(
                note = note.toDomain(folderName),
                tags = tags.map { it.toDomain() },
                attachments = attachments.map { it.toDomain() },
            )
        }

    suspend fun getNote(noteId: String): Note? = noteDao.getById(noteId)?.toDomain()

    suspend fun getDetail(noteId: String): NoteDetail? {
        val note = noteDao.getById(noteId) ?: return null
        val tags = tagDao.getTagsForNote(noteId).map { it.toDomain() }
        val attachments = db.attachmentDao().getForNote(noteId).map { it.toDomain() }
        val folderName = note.folderId?.let { folderDao.getById(it)?.name }
        return NoteDetail(note.toDomain(folderName), tags, attachments)
    }

    open suspend fun createNote(
        title: String,
        body: String,
        folderId: String? = null,
        now: Long = System.currentTimeMillis(),
    ): Note {
        val note = NoteEntity(
            id = UUID.randomUUID().toString(),
            title = title,
            body = body,
            createdAt = now,
            updatedAt = now,
            folderId = folderId,
        )
        noteDao.insert(note)
        return note.toDomain()
    }

    /** Writes an existing note. Returns the persisted note (with new updatedAt and folder name). */
    open suspend fun updateNote(
        id: String,
        title: String,
        body: String,
        folderId: String?,
        now: Long = System.currentTimeMillis(),
    ): Note? = db.withTransaction {
        val existing = noteDao.getById(id) ?: return@withTransaction null
        val updated = existing.copy(
            title = title,
            body = body,
            folderId = folderId,
            updatedAt = now,
        )
        noteDao.update(updated)
        val folderName = folderId?.let { folderDao.getById(it)?.name }
        updated.toDomain(folderName)
    }

    suspend fun setPinned(id: String, pinned: Boolean, now: Long = System.currentTimeMillis()) {
        noteDao.setPinned(id, pinned, now)
    }

    suspend fun setArchived(id: String, archived: Boolean, now: Long = System.currentTimeMillis()) {
        noteDao.setArchived(id, archived, now)
    }

    suspend fun moveToTrash(id: String, now: Long = System.currentTimeMillis()) {
        noteDao.moveToTrash(id, now)
    }

    /** Restores a trashed note to its original folder, or to no folder if that folder no longer exists. */
    suspend fun restoreFromTrash(id: String, now: Long = System.currentTimeMillis()): Boolean = db.withTransaction {
        val trashed = noteDao.getTrashed(id) ?: return@withTransaction false
        val target = trashed.originalFolderId?.takeIf { folderDao.getById(it) != null }
        noteDao.restore(id, target, now)
        true
    }

    /** Permanently deletes a trashed note. Refuses to hard-delete a live note. */
    suspend fun deletePermanently(id: String): Boolean {
        val trashed = noteDao.getTrashed(id) ?: return false
        noteDao.deletePermanently(trashed.id)
        return true
    }

    suspend fun search(query: String): List<Note> {
        val normalized = query.trim()
        if (normalized.isEmpty()) return emptyList()
        val escaped = escapeLike(normalized)
        return noteDao.search(escaped).map { it.toDomain() }
    }

    // ---- Folders ----

    suspend fun createFolder(name: String, now: Long = System.currentTimeMillis()): Result<Folder> {
        val clean = name.trim()
        if (clean.isEmpty()) return Result.failure(IllegalArgumentException("文件夹名称不能为空"))
        if (clean.length > 60) return Result.failure(IllegalArgumentException("文件夹名称不能超过 60 个字符"))
        if (folderDao.findByName(clean) != null) return Result.failure(IllegalStateException("已存在同名文件夹"))
        val entity = FolderEntity(
            id = UUID.randomUUID().toString(),
            name = clean,
            createdAt = now,
            sortOrder = folderDao.getAll().size,
        )
        folderDao.insert(entity)
        return Result.success(entity.toDomain())
    }

    suspend fun renameFolder(id: String, name: String): Result<Unit> {
        val clean = name.trim()
        if (clean.isEmpty()) return Result.failure(IllegalArgumentException("文件夹名称不能为空"))
        if (clean.length > 60) return Result.failure(IllegalArgumentException("文件夹名称不能超过 60 个字符"))
        val existing = folderDao.getById(id) ?: return Result.failure(IllegalStateException("文件夹不存在"))
        val duplicate = folderDao.findByName(clean)
        if (duplicate != null && duplicate.id != existing.id) {
            return Result.failure(IllegalStateException("已存在同名文件夹"))
        }
        folderDao.rename(id, clean)
        return Result.success(Unit)
    }

    /** Deletes a folder, keeping every note. Notes become unfiled (no folder). */
    suspend fun deleteFolderKeepingNotes(id: String) {
        db.withTransaction {
            noteDao.detachFolder(id)
            folderDao.delete(id)
        }
    }

    /** Deletes a folder and moves its live notes to trash in one transaction. */
    suspend fun deleteFolderAndTrashNotes(id: String, now: Long = System.currentTimeMillis()) {
        db.withTransaction {
            val notes = noteDao.getAllLive().filter { it.folderId == id }
            notes.forEach { note ->
                noteDao.moveToTrash(note.id, now)
            }
            folderDao.delete(id)
        }
    }

    suspend fun countLiveNotesInFolder(id: String): Int = folderDao.countLiveNotes(id)

    // ---- Tags ----

    suspend fun addTagToNote(noteId: String, rawName: String): Result<Tag> = db.withTransaction {
        val name = rawName.trim().removePrefix("#").trim()
        if (name.isEmpty()) return@withTransaction Result.failure(IllegalArgumentException("标签名称不能为空"))
        if (name.length > 30) return@withTransaction Result.failure(IllegalArgumentException("标签名称不能超过 30 个字符"))
        val tag = tagDao.findByName(name) ?: run {
            val entity = TagEntity(UUID.randomUUID().toString(), name, System.currentTimeMillis())
            tagDao.insert(entity)
            entity
        }
        tagDao.link(NoteTagCrossRef(noteId, tag.id))
        Result.success(tag.toDomain())
    }

    suspend fun removeTagFromNote(noteId: String, tagId: String) {
        tagDao.unlink(noteId, tagId)
    }

    suspend fun deleteTag(tagId: String) {
        tagDao.delete(tagId)
    }

    suspend fun getTagNames(noteId: String): List<Tag> = tagDao.getTagsForNote(noteId).map { it.toDomain() }

    companion object {
        /** Escapes LIKE wildcards so user input is treated literally. */
        fun escapeLike(input: String): String = input
            .replace("\\", "\\\\")
            .replace("%", "\\%")
            .replace("_", "\\_")
    }
}
