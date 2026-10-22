package com.suijian.notes

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.suijian.notes.data.AttachmentStore
import com.suijian.notes.data.NoteRepository
import com.suijian.notes.data.backup.BackupManager
import com.suijian.notes.data.db.AppDatabase
import org.robolectric.RuntimeEnvironment
import java.io.File

/**
 * Test helpers that create a real in-memory Room database and a private attachment directory
 * per test. Migrations are included so schema assumptions match production.
 */
object TestGraph {
    fun context(): Context = ApplicationProvider.getApplicationContext()

    /**
     * Direct executors keep Room work on the calling thread, so coroutine-test schedulers observe
     * writes deterministically. Use for tests that only perform writes/reads.
     *
     * Do NOT collect Room @Query flows from this variant: a suspending transaction's thread-local
     * marker leaks into subsequent flow queries on the same thread. Use [flowDatabase] instead.
     */
    fun database(): AppDatabase {
        val direct = java.util.concurrent.Executor { it.run() }
        return Room.inMemoryDatabaseBuilder(context(), AppDatabase::class.java)
            .addMigrations(*AppDatabase.ALL_MIGRATIONS)
            .setQueryExecutor(direct)
            .setTransactionExecutor(direct)
            .allowMainThreadQueries()
            .build()
    }

    /** Real background executors, required for Room invalidation-tracker flow tests. */
    fun flowDatabase(): AppDatabase {
        val executor = java.util.concurrent.Executors.newSingleThreadExecutor()
        return Room.inMemoryDatabaseBuilder(context(), AppDatabase::class.java)
            .addMigrations(*AppDatabase.ALL_MIGRATIONS)
            .setQueryExecutor(executor)
            .setTransactionExecutor(executor)
            .allowMainThreadQueries()
            .build()
    }

    fun attachmentStore(
        db: AppDatabase,
        context: Context = context(),
        io: kotlinx.coroutines.CoroutineDispatcher = kotlinx.coroutines.Dispatchers.IO,
    ): AttachmentStore = AttachmentStore(context, db.attachmentDao(), io)

    fun repository(db: AppDatabase): NoteRepository = NoteRepository(db)

    fun backupManager(db: AppDatabase, store: AttachmentStore): BackupManager =
        BackupManager(db, store, appVersion = "test")

    /** Writes a fake image into private storage without touching content resolvers. */
    fun seedAttachmentFile(store: AttachmentStore, bytes: ByteArray, extension: String = "png"): String {
        val name = "seed-${System.nanoTime()}.$extension"
        val file = store.fileFor(name)
        file.parentFile?.mkdirs()
        file.writeBytes(bytes)
        return name
    }

    fun clearAttachments(context: Context = context()) {
        File(context.filesDir, "attachments").deleteRecursively()
    }
}
