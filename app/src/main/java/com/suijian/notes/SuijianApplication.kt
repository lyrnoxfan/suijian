package com.suijian.notes

import android.app.Application
import com.suijian.notes.data.AttachmentStore
import com.suijian.notes.data.NoteRepository
import com.suijian.notes.data.SettingsRepository
import com.suijian.notes.data.backup.BackupManager
import com.suijian.notes.data.db.AppDatabase

/**
 * Manual dependency container. Deliberately not Hilt: the graph is small and explicit.
 * Everything is created lazily on the main thread; Room itself does no I/O at construction.
 */
class SuijianApplication : Application() {

    val container: AppContainer by lazy { AppContainer(this) }

    override fun onCreate() {
        super.onCreate()
        instance = this
    }

    companion object {
        lateinit var instance: SuijianApplication
            private set
    }
}

class AppContainer(application: Application) {
    val database: AppDatabase = AppDatabase.build(application)
    val noteRepository: NoteRepository = NoteRepository(database)
    val settingsRepository: SettingsRepository = SettingsRepository(application)
    val attachmentStore: AttachmentStore = AttachmentStore(application, database.attachmentDao())
    val backupManager: BackupManager = BackupManager(
        db = database,
        attachmentStore = attachmentStore,
        appVersion = BuildConfig.VERSION_NAME,
    )

    companion object {
        /** Default debounce for autosave and search, in milliseconds. */
        const val AUTOSAVE_DEBOUNCE_MS = 600L
        const val SEARCH_DEBOUNCE_MS = 300L
    }
}
