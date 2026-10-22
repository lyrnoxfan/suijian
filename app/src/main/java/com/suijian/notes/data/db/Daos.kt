package com.suijian.notes.data.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

data class NoteTagRow(
    val noteId: String,
    val tagId: String,
    val tagName: String,
)

data class NoteListRow(
    val id: String,
    val title: String,
    val body: String,
    val createdAt: Long,
    val updatedAt: Long,
    val folderId: String?,
    val originalFolderId: String?,
    val pinned: Boolean,
    val archived: Boolean,
    val deletedAt: Long?,
    val folderName: String?,
)

@Dao
interface NoteDao {

    @Query(
        """
        SELECT n.*, f.name AS folderName
        FROM notes AS n
        LEFT JOIN folders AS f ON f.id = n.folderId
        WHERE n.deletedAt IS NULL AND n.archived = :archived
          AND (:folderId IS NULL OR n.folderId = :folderId)
          AND (:tagId IS NULL OR EXISTS (SELECT 1 FROM note_tags AS nt WHERE nt.noteId = n.id AND nt.tagId = :tagId))
        ORDER BY n.pinned DESC,
          CASE WHEN :sortOrder = 'created' THEN n.createdAt END DESC,
          CASE WHEN :sortOrder = 'title' THEN n.title COLLATE NOCASE END ASC,
          CASE WHEN :sortOrder = 'updated' THEN n.updatedAt END DESC,
          n.updatedAt DESC
        """,
    )
    fun observeList(archived: Boolean, folderId: String?, tagId: String?, sortOrder: String): Flow<List<NoteListRow>>

    @Query(
        """
        SELECT n.*, f.name AS folderName
        FROM notes AS n
        LEFT JOIN folders AS f ON f.id = n.folderId
        WHERE n.deletedAt IS NOT NULL
        ORDER BY n.deletedAt DESC
        """,
    )
    fun observeTrash(): Flow<List<NoteListRow>>

    @Query(
        """
        SELECT n.*, f.name AS folderName
        FROM notes AS n
        LEFT JOIN folders AS f ON f.id = n.folderId
        WHERE n.deletedAt IS NULL
          AND (
            n.title LIKE '%' || :query || '%' ESCAPE '\'
            OR n.body LIKE '%' || :query || '%' ESCAPE '\'
            OR EXISTS (SELECT 1 FROM folders AS sf WHERE sf.id = n.folderId AND sf.name LIKE '%' || :query || '%' ESCAPE '\')
            OR EXISTS (
              SELECT 1 FROM note_tags AS nt
              JOIN tags AS t ON t.id = nt.tagId
              WHERE nt.noteId = n.id AND t.name LIKE '%' || :query || '%' ESCAPE '\'
            )
          )
        ORDER BY n.updatedAt DESC
        """,
    )
    suspend fun search(query: String): List<NoteListRow>

    @Query("SELECT * FROM notes WHERE id = :id LIMIT 1")
    suspend fun getById(id: String): NoteEntity?

    @Query("SELECT * FROM notes WHERE id = :id LIMIT 1")
    fun observeById(id: String): Flow<NoteEntity?>

    @Query("SELECT * FROM notes WHERE deletedAt IS NULL")
    suspend fun getAllLive(): List<NoteEntity>

    @Query("SELECT * FROM notes")
    suspend fun getAllIncludingDeleted(): List<NoteEntity>

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insert(note: NoteEntity)

    @Update
    suspend fun update(note: NoteEntity)

    @Query(
        """
        UPDATE notes
        SET pinned = :pinned, updatedAt = :now
        WHERE id = :id AND deletedAt IS NULL
        """,
    )
    suspend fun setPinned(id: String, pinned: Boolean, now: Long)

    @Query(
        """
        UPDATE notes
        SET archived = :archived, updatedAt = :now
        WHERE id = :id AND deletedAt IS NULL
        """,
    )
    suspend fun setArchived(id: String, archived: Boolean, now: Long)

    @Query(
        """
        UPDATE notes
        SET deletedAt = :now, originalFolderId = folderId, archived = 0, pinned = 0
        WHERE id = :id AND deletedAt IS NULL
        """,
    )
    suspend fun moveToTrash(id: String, now: Long)

    @Query("SELECT * FROM notes WHERE id = :id AND deletedAt IS NOT NULL LIMIT 1")
    suspend fun getTrashed(id: String): NoteEntity?

    @Query(
        """
        UPDATE notes
        SET deletedAt = NULL, folderId = :restoreFolderId, pinned = 0, archived = 0, updatedAt = :now
        WHERE id = :id AND deletedAt IS NOT NULL
        """,
    )
    suspend fun restore(id: String, restoreFolderId: String?, now: Long)

    @Query(
        """
        UPDATE notes
        SET folderId = NULL
        WHERE folderId = :folderId
        """,
    )
    suspend fun detachFolder(folderId: String)

    @Query("DELETE FROM notes WHERE id = :id AND deletedAt IS NOT NULL")
    suspend fun deletePermanently(id: String)

    @Query("SELECT COUNT(*) FROM notes WHERE folderId = :folderId AND deletedAt IS NULL")
    suspend fun countInFolder(folderId: String): Int

    @Query("SELECT COUNT(*) FROM notes")
    suspend fun countAll(): Int
}

@Dao
interface FolderDao {

    @Query("SELECT * FROM folders ORDER BY sortOrder ASC, name COLLATE NOCASE ASC")
    fun observeAll(): Flow<List<FolderEntity>>

    @Query("SELECT * FROM folders ORDER BY sortOrder ASC, name COLLATE NOCASE ASC")
    suspend fun getAll(): List<FolderEntity>

    @Query("SELECT * FROM folders WHERE id = :id LIMIT 1")
    suspend fun getById(id: String): FolderEntity?

    @Query("SELECT * FROM folders WHERE name = :name COLLATE NOCASE LIMIT 1")
    suspend fun findByName(name: String): FolderEntity?

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insert(folder: FolderEntity)

    @Query("UPDATE folders SET name = :name WHERE id = :id")
    suspend fun rename(id: String, name: String)

    @Query("DELETE FROM folders WHERE id = :id")
    suspend fun delete(id: String)

    @Query("SELECT COUNT(*) FROM notes WHERE folderId = :folderId AND deletedAt IS NULL")
    suspend fun countLiveNotes(folderId: String): Int
}

@Dao
interface TagDao {

    @Query("SELECT * FROM tags ORDER BY name COLLATE NOCASE ASC")
    fun observeAll(): Flow<List<TagEntity>>

    @Query("SELECT * FROM tags ORDER BY name COLLATE NOCASE ASC")
    suspend fun getAll(): List<TagEntity>

    @Query("SELECT * FROM tags WHERE id = :id LIMIT 1")
    suspend fun getById(id: String): TagEntity?

    @Query("SELECT * FROM tags WHERE name = :name COLLATE NOCASE LIMIT 1")
    suspend fun findByName(name: String): TagEntity?

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insert(tag: TagEntity)

    @Query("DELETE FROM tags WHERE id = :id")
    suspend fun delete(id: String)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun link(crossRef: NoteTagCrossRef)

    @Query("DELETE FROM note_tags WHERE noteId = :noteId AND tagId = :tagId")
    suspend fun unlink(noteId: String, tagId: String)

    @Query("DELETE FROM note_tags WHERE noteId = :noteId")
    suspend fun clearNoteTags(noteId: String)

    @Query(
        """
        SELECT t.* FROM tags AS t
        JOIN note_tags AS nt ON nt.tagId = t.id
        WHERE nt.noteId = :noteId
        ORDER BY t.name COLLATE NOCASE ASC
        """,
    )
    fun observeTagsForNote(noteId: String): Flow<List<TagEntity>>

    @Query(
        """
        SELECT t.* FROM tags AS t
        JOIN note_tags AS nt ON nt.tagId = t.id
        WHERE nt.noteId = :noteId
        ORDER BY t.name COLLATE NOCASE ASC
        """,
    )
    suspend fun getTagsForNote(noteId: String): List<TagEntity>

    @Query("SELECT * FROM note_tags")
    suspend fun getAllLinks(): List<NoteTagCrossRef>

    @Query(
        """
        SELECT nt.noteId AS noteId, t.id AS tagId, t.name AS tagName
        FROM note_tags AS nt
        JOIN tags AS t ON t.id = nt.tagId
        ORDER BY t.name COLLATE NOCASE ASC
        """,
    )
    fun observeAllLinksWithNames(): Flow<List<NoteTagRow>>

    @Query(
        """
        SELECT t.* FROM tags AS t
        JOIN note_tags AS nt ON nt.tagId = t.id
        WHERE nt.noteId IN (:noteIds)
        ORDER BY t.name COLLATE NOCASE ASC
        """,
    )
    suspend fun getTagsForNotes(noteIds: List<String>): List<TagEntity>
}

@Dao
interface AttachmentDao {

    @Query("SELECT * FROM attachments WHERE noteId = :noteId ORDER BY createdAt ASC")
    fun observeForNote(noteId: String): Flow<List<AttachmentEntity>>

    @Query("SELECT * FROM attachments WHERE noteId = :noteId ORDER BY createdAt ASC")
    suspend fun getForNote(noteId: String): List<AttachmentEntity>

    @Query("SELECT * FROM attachments WHERE id = :id LIMIT 1")
    suspend fun getById(id: String): AttachmentEntity?

    @Query("SELECT * FROM attachments")
    suspend fun getAll(): List<AttachmentEntity>

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insert(attachment: AttachmentEntity)

    @Query("DELETE FROM attachments WHERE id = :id")
    suspend fun delete(id: String)

    @Query("DELETE FROM attachments WHERE noteId = :noteId")
    suspend fun deleteForNote(noteId: String)

    @Query("SELECT COUNT(*) FROM attachments")
    suspend fun countAll(): Int
}
