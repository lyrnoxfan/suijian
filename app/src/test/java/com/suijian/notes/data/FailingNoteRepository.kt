package com.suijian.notes.data

import com.suijian.notes.data.db.AppDatabase

/**
 * A repository wrapper used to simulate write failures without changing production code.
 * It delegates to the real database, then throws for configured operations.
 */
class FailingNoteRepository(
    db: AppDatabase,
    var failWrites: Boolean = false,
) : NoteRepository(db) {
    override suspend fun updateNote(
        id: String,
        title: String,
        body: String,
        folderId: String?,
        now: Long,
    ): com.suijian.notes.domain.Note? {
        if (failWrites) throw java.io.IOException("模拟磁盘写入失败")
        return super.updateNote(id, title, body, folderId, now)
    }

    override suspend fun createNote(
        title: String,
        body: String,
        folderId: String?,
        now: Long,
    ): com.suijian.notes.domain.Note {
        if (failWrites) throw java.io.IOException("模拟磁盘写入失败")
        return super.createNote(title, body, folderId, now)
    }
}
