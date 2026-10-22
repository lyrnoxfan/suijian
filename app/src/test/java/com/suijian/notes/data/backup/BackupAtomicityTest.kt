package com.suijian.notes.data.backup

import com.suijian.notes.TestGraph
import com.suijian.notes.data.db.AppDatabase
import com.suijian.notes.data.db.AttachmentEntity
import com.suijian.notes.data.db.FolderEntity
import com.suijian.notes.data.db.NoteEntity
import com.suijian.notes.data.db.TagEntity
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/**
 * Imports must be all-or-nothing: any failure leaves the pre-existing library byte-for-byte intact.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class BackupAtomicityTest {

    private lateinit var db: AppDatabase
    private lateinit var store: com.suijian.notes.data.AttachmentStore
    private lateinit var manager: BackupManager
    private val json = Json { encodeDefaults = true; prettyPrint = true }

    @Before
    fun setUp() {
        TestGraph.clearAttachments()
        db = TestGraph.database()
        store = TestGraph.attachmentStore(db)
        manager = TestGraph.backupManager(db, store)
    }

    @After
    fun tearDown() {
        db.close()
        TestGraph.clearAttachments()
    }

    private fun snapshot(): String = runBlocking {
        val notes = db.noteDao().getAllIncludingDeleted().sortedBy { it.id }
        val folders = db.folderDao().getAll().sortedBy { it.id }
        val tags = db.tagDao().getAll().sortedBy { it.id }
        val atts = db.attachmentDao().getAll().sortedBy { it.id }
        buildString {
            notes.forEach { append(it.toString()).append('\n') }
            folders.forEach { append(it.toString()).append('\n') }
            tags.forEach { append(it.toString()).append('\n') }
            atts.forEach { append(it.toString()).append('\n') }
            db.tagDao().getAllLinks().sortedBy { it.noteId + it.tagId }.forEach { append(it.toString()).append('\n') }
        }
    }

    private fun seedLocalData() = runBlocking {
        db.folderDao().insert(FolderEntity("local-folder", "本地文件夹", 1, 0))
        db.tagDao().insert(TagEntity("local-tag", "本地标签", 1))
        db.noteDao().insert(
            NoteEntity("local-note", "本地笔记", "不应被修改", 1, 2, "local-folder"),
        )
        db.tagDao().link(com.suijian.notes.data.db.NoteTagCrossRef("local-note", "local-tag"))
        val file = TestGraph.seedAttachmentFile(store, byteArrayOf(5, 5, 5))
        db.attachmentDao().insert(
            AttachmentEntity("local-att", "local-note", file, "image/png", 3, AttachmentStoreCompanion.sha(byteArrayOf(5, 5, 5)), 1),
        )
    }

    private object AttachmentStoreCompanion {
        fun sha(bytes: ByteArray) = com.suijian.notes.data.AttachmentStore.sha256(bytes)
    }

    private fun buildBackupZip(attachmentsOverride: Map<String, ByteArray>? = null): ByteArray {
        val data = BackupData(
            folders = listOf(BackupFolder("new-folder", "新文件夹", 10, 0)),
            tags = listOf(BackupTag("new-tag", "新标签", 10)),
            notes = listOf(
                BackupNote("new-note", "新笔记", "来自备份", 10, 20, folderId = "new-folder"),
            ),
            noteTags = emptyList(),
            attachments = emptyList(),
        )
        val dataBytes = json.encodeToString(BackupData.serializer(), data).toByteArray()
        val manifest = BackupManifest(
            formatVersion = BACKUP_FORMAT_VERSION,
            appVersion = "test",
            exportedAtEpochMillis = 100,
            counts = BackupCounts(1, 1, 1, 0),
            dataSha256 = BackupManager.sha256(dataBytes),
        )
        val out = ByteArrayOutputStream()
        ZipOutputStream(out).use { zip ->
            zip.putNextEntry(ZipEntry(MANIFEST_ENTRY))
            zip.write(json.encodeToString(BackupManifest.serializer(), manifest).toByteArray())
            zip.closeEntry()
            zip.putNextEntry(ZipEntry(DATA_ENTRY))
            zip.write(dataBytes)
            zip.closeEntry()
        }
        return out.toByteArray()
    }

    @Test
    fun `corrupted backup leaves library completely unchanged`() = runBlocking {
        seedLocalData()
        val before = snapshot()
        val corrupted = buildBackupZip().copyOf().also { it[it.size / 2] = (it[it.size / 2] + 1).toByte() }
        val error = runCatching { manager.import(ByteArrayInputStream(corrupted), ImportMode.SKIP_DUPLICATES) }
        assertTrue(error.isFailure)
        assertEquals(before, snapshot())
        assertEquals(1, db.noteDao().countAll())
        assertTrue(store.fileFor(db.attachmentDao().getById("local-att")!!.fileName).exists())
    }

    @Test
    fun `mid-transaction database failure rolls back rows and removes copied files`() = runBlocking {
        seedLocalData()
        val before = snapshot()

        // Valid backup with one note and one attachment, created from a second note.
        val repo = com.suijian.notes.data.NoteRepository(db)
        val sourceNote = repo.createNote("备份源", "正文")
        val fileName = TestGraph.seedAttachmentFile(store, byteArrayOf(1, 2, 3))
        db.attachmentDao().insert(
            AttachmentEntity("src-att", sourceNote.id, fileName, "image/png", 3, com.suijian.notes.data.AttachmentStore.sha256(byteArrayOf(1, 2, 3)), 1),
        )
        val out = ByteArrayOutputStream()
        manager.exportTo(out)
        val validBackup = out.toByteArray()

        // Return the library to the pre-export state.
        db.attachmentDao().delete("src-att")
        db.noteDao().moveToTrash(sourceNote.id, 5)
        db.noteDao().deletePermanently(sourceNote.id)
        val beforeImport = snapshot()
        val filesBefore = java.io.File(TestGraph.context().filesDir, "attachments").listFiles()?.size ?: 0

        // Force the attachment INSERT to fail *after* the note was inserted and the image file
        // copied. Room must roll back the transaction and our code must delete the copied file.
        db.openHelper.writableDatabase.execSQL(
            "CREATE TRIGGER fail_attachment_insert BEFORE INSERT ON attachments " +
                "WHEN NEW.id != 'local-att' BEGIN SELECT RAISE(ABORT, 'simulated disk failure'); END",
        )
        val error = runCatching { manager.import(ByteArrayInputStream(validBackup), ImportMode.SKIP_DUPLICATES) }
        assertTrue("import should fail", error.isFailure)
        assertTrue(error.exceptionOrNull() is BackupException)
        assertEquals("数据库必须完全回滚", beforeImport, snapshot())
        val filesAfterFailure = java.io.File(TestGraph.context().filesDir, "attachments").listFiles()?.size ?: 0
        assertEquals("复制失败的附件文件必须清理", filesBefore, filesAfterFailure)

        db.openHelper.writableDatabase.execSQL("DROP TRIGGER fail_attachment_insert")
        // A valid import afterwards still works, proving no partial state remains.
        val summary = manager.import(ByteArrayInputStream(validBackup), ImportMode.SKIP_DUPLICATES)
        assertEquals(1, summary.addedNotes)
        assertEquals(1, summary.addedAttachments)
        // Local rows are still exactly as they were; the imported note is additive only.
        assertTrue(snapshot().contains("NoteEntity(id=local-note, title=本地笔记, body=不应被修改"))
        assertTrue(snapshot().contains("NoteEntity(id=local-folder") || snapshot().contains("FolderEntity(id=local-folder"))
    }

    @Test
    fun `summary separates added skipped copied and failed counts`() = runBlocking {
        seedLocalData()
        val repo = com.suijian.notes.data.NoteRepository(db)
        val duplicate = repo.createNote("重复", "旧")
        val out = ByteArrayOutputStream()
        manager.exportTo(out)
        val bytes = out.toByteArray()

        val skip = manager.import(ByteArrayInputStream(bytes), ImportMode.SKIP_DUPLICATES)
        assertEquals(0, skip.addedNotes)
        assertEquals(2, skip.skippedNotes)
        assertEquals(0, skip.copiedNotes)
        assertEquals(0, skip.failed)

        val copy = manager.import(ByteArrayInputStream(bytes), ImportMode.IMPORT_AS_COPY)
        assertEquals(0, copy.addedNotes)
        assertEquals(2, copy.copiedNotes)
        assertEquals(0, copy.skippedNotes)
    }

    // helpers
    private fun buildZipWithDuplicate(entries: Map<String, ByteArray>, duplicate: String): ByteArray {
        val out = ByteArrayOutputStream()
        ZipOutputStream(out).use { zip ->
            entries.forEach { (name, content) ->
                zip.putNextEntry(ZipEntry(name))
                zip.write(content)
                zip.closeEntry()
            }
            zip.putNextEntry(ZipEntry(duplicate))
            zip.write(entries.getValue(duplicate))
            zip.closeEntry()
        }
        return out.toByteArray()
    }

    private fun buildZipEntries(bytes: ByteArray): LinkedHashMap<String, ByteArray> {
        val result = LinkedHashMap<String, ByteArray>()
        java.util.zip.ZipInputStream(ByteArrayInputStream(bytes)).use { zip ->
            var e = zip.nextEntry
            while (e != null) {
                if (!e.isDirectory) result[e.name] = zip.readBytes()
                zip.closeEntry()
                e = zip.nextEntry
            }
        }
        return result
    }

    private fun rewrite(
        entries: Map<String, ByteArray>,
        transform: (Map<String, ByteArray>) -> Map<String, ByteArray>,
    ): ByteArray {
        val out = ByteArrayOutputStream()
        ZipOutputStream(out).use { zip ->
            transform(entries).forEach { (name, content) ->
                zip.putNextEntry(ZipEntry(name))
                zip.write(content)
                zip.closeEntry()
            }
        }
        return out.toByteArray()
    }
}
