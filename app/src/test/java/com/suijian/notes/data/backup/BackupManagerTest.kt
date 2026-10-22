package com.suijian.notes.data.backup

import com.suijian.notes.TestGraph
import com.suijian.notes.data.AttachmentStore
import com.suijian.notes.data.db.AppDatabase
import com.suijian.notes.data.db.AttachmentEntity
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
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

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class BackupManagerTest {

    private lateinit var db: AppDatabase
    private lateinit var store: AttachmentStore
    private lateinit var manager: BackupManager
    private lateinit var repository: com.suijian.notes.data.NoteRepository

    private val png = byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 1, 2, 3, 4)

    @Before
    fun setUp() {
        db = TestGraph.database()
        store = TestGraph.attachmentStore(db)
        manager = TestGraph.backupManager(db, store)
        repository = TestGraph.repository(db)
        TestGraph.clearAttachments()
    }

    @After
    fun tearDown() {
        db.close()
        TestGraph.clearAttachments()
    }

    private suspend fun seedLibrary(): Seed {
        val folder = repository.createFolder("工作").getOrThrow()
        val note = repository.createNote("周报", "本周完成：导入导出", folderId = folder.id, now = 10)
        repository.addTagToNote(note.id, "总结")
        val fileName = TestGraph.seedAttachmentFile(store, png)
        val sha = AttachmentStore.sha256(png)
        db.attachmentDao().insert(
            AttachmentEntity("att-1", note.id, fileName, "image/png", png.size.toLong(), sha, 11),
        )
        val trashed = repository.createNote("废稿", "旧内容", now = 12)
        repository.moveToTrash(trashed.id, now = 13)
        return Seed(noteId = note.id, folderId = folder.id, tagId = repository.getTagNames(note.id).single().id)
    }

    private data class Seed(val noteId: String, val folderId: String, val tagId: String)

    private suspend fun exportBytes(): ByteArray {
        val out = ByteArrayOutputStream()
        manager.exportTo(out)
        return out.toByteArray()
    }

    private suspend fun assertLibraryUnchanged(expectedNotes: Int, expectedAttachments: Int) {
        assertEquals(expectedNotes, db.noteDao().countAll())
        assertEquals(expectedAttachments, db.attachmentDao().countAll())
    }

    @Test
    fun `round trip export then import into fresh database`() = runTest {
        val seed = seedLibrary()
        val bytes = exportBytes()
        assertTrue(bytes.isNotEmpty())

        db.close()
        val fresh = TestGraph.database()
        db = fresh
        val freshStore = TestGraph.attachmentStore(fresh)
        freshStore.fileFor("x").parentFile?.mkdirs()
        val freshManager = BackupManager(fresh, freshStore, "test")

        val preview = freshManager.readForPreview(ByteArrayInputStream(bytes)).preview
        assertEquals(2, preview.noteCount)
        assertEquals(1, preview.folderCount)
        assertEquals(1, preview.tagCount)
        assertEquals(1, preview.attachmentCount)
        assertEquals(0, preview.duplicateNoteCount)

        val summary = freshManager.import(ByteArrayInputStream(bytes), ImportMode.SKIP_DUPLICATES)
        assertEquals(2, summary.addedNotes)
        assertEquals(0, summary.skippedNotes)
        assertEquals(1, summary.addedAttachments)
        assertEquals(1, summary.addedFolders)
        assertEquals(1, summary.addedTags)

        val restored = fresh.noteDao().getById(seed.noteId)!!
        assertEquals("周报", restored.title)
        assertEquals(seed.folderId, restored.folderId)
        assertEquals(1, fresh.noteDao().getTrashed(fresh.noteDao().getAllIncludingDeleted().first { it.title == "废稿" }.id)?.let { 1 } ?: 0)
        val tags = fresh.tagDao().getTagsForNote(seed.noteId)
        assertEquals(listOf("总结"), tags.map { it.name })
        val attachment = fresh.attachmentDao().getForNote(seed.noteId).single()
        assertArrayEquals(png, freshStore.fileFor(attachment.fileName).readBytes())
        assertEquals(png.size.toLong(), attachment.sizeBytes)
        fresh.close()
    }

    @Test
    fun `duplicate IDs are skipped by default and existing data untouched`() = runTest {
        seedLibrary()
        val bytes = exportBytes()
        val beforeNotes = db.noteDao().getAllIncludingDeleted().sortedBy { it.id }
        val beforeAttachments = db.attachmentDao().countAll()

        val summary = manager.import(ByteArrayInputStream(bytes), ImportMode.SKIP_DUPLICATES)
        assertEquals(0, summary.addedNotes)
        assertEquals(2, summary.skippedNotes)
        assertEquals(0, summary.addedAttachments)
        assertEquals(beforeNotes, db.noteDao().getAllIncludingDeleted().sortedBy { it.id })
        assertEquals(beforeAttachments, db.attachmentDao().countAll())
    }

    @Test
    fun `import as copy generates new IDs and keeps original notes`() = runTest {
        val seed = seedLibrary()
        val bytes = exportBytes()
        val summary = manager.import(ByteArrayInputStream(bytes), ImportMode.IMPORT_AS_COPY)
        assertEquals(0, summary.addedNotes)
        assertEquals(2, summary.copiedNotes)
        assertEquals(4, db.noteDao().countAll())
        // Only the note with an image has an attachment to copy.
        assertEquals(1, summary.addedAttachments)

        val copies = db.noteDao().getAllIncludingDeleted().filter { it.id != seed.noteId && it.title == "周报" }
        assertEquals(1, copies.size)
        assertNotEquals(seed.noteId, copies.single().id)
        assertEquals(seed.folderId, copies.single().folderId)
        // Copy attachments are independent files; original is intact.
        val original = db.attachmentDao().getForNote(seed.noteId).single()
        val copied = db.attachmentDao().getForNote(copies.single().id).single()
        assertNotEquals(original.fileName, copied.fileName)
        assertArrayEquals(png, store.fileFor(original.fileName).readBytes())
        assertArrayEquals(png, store.fileFor(copied.fileName).readBytes())
    }

    @Test
    fun `corrupted data checksum is rejected and database unchanged`() = runTest {
        seedLibrary()
        val bytes = exportBytes()
        // Flip a byte inside data.json by rebuilding the zip with modified content.
        val modified = rewriteZip(bytes) { name, content ->
            if (name == DATA_ENTRY) content.copyOf().also { it[it.size / 2] = (it[it.size / 2] + 1).toByte() } else content
        }
        val before = db.noteDao().countAll()
        val error = runCatching { manager.import(ByteArrayInputStream(modified), ImportMode.SKIP_DUPLICATES) }.exceptionOrNull()
        assertTrue(error is BackupException)
        assertTrue(error!!.message!!.contains("校验"))
        assertEquals(before, db.noteDao().countAll())
        assertEquals(1, db.attachmentDao().countAll())
    }

    @Test
    fun `unknown future version is refused safely`() = runTest {
        seedLibrary()
        val bytes = exportBytes()
        val modified = rewriteZip(bytes) { name, content ->
            if (name == MANIFEST_ENTRY) {
                content.toString(Charsets.UTF_8)
                    .replace("\"formatVersion\": 1", "\"formatVersion\": 99")
                    .toByteArray(Charsets.UTF_8)
            } else content
        }
        val error = runCatching { manager.import(ByteArrayInputStream(modified), ImportMode.SKIP_DUPLICATES) }.exceptionOrNull()
        assertTrue(error is BackupException)
        assertTrue(error!!.message!!.contains("更新版本"))
        // The seed library itself created one tag; the rejected import must not add another.
        assertEquals(2, db.noteDao().countAll())
        assertEquals(1, db.tagDao().getAll().size)
    }

    @Test
    fun `missing attachment entry is rejected before writing`() = runTest {
        seedLibrary()
        val bytes = exportBytes()
        val modified = rewriteZip(bytes) { name, content ->
            if (name.startsWith(ATTACHMENT_PREFIX)) null else content
        }
        val error = runCatching { manager.import(ByteArrayInputStream(modified), ImportMode.SKIP_DUPLICATES) }.exceptionOrNull()
        assertTrue(error is BackupException)
        assertTrue(error!!.message!!.contains("附件"))
        assertEquals(2, db.noteDao().countAll())
        assertEquals(1, db.attachmentDao().countAll())
    }

    @Test
    fun `attachment hash mismatch is rejected`() = runTest {
        seedLibrary()
        val bytes = exportBytes()
        val modified = rewriteZip(bytes) { name, content ->
            if (name.startsWith(ATTACHMENT_PREFIX)) content.copyOf().also { it[0] = (it[0] + 9).toByte() } else content
        }
        val error = runCatching { manager.import(ByteArrayInputStream(modified), ImportMode.SKIP_DUPLICATES) }.exceptionOrNull()
        assertTrue(error is BackupException)
        assertTrue(error!!.message!!.contains("附件校验失败"))
        assertEquals(2, db.noteDao().countAll())
        assertEquals(1, db.attachmentDao().countAll())
    }

    @Test
    fun `zip path traversal entry is rejected`() = runTest {
        val malicious = buildZip {
            putNextEntry(ZipEntry("../evil.txt"))
            write("pwned".toByteArray())
            closeEntry()
        }
        val error = runCatching { manager.import(ByteArrayInputStream(malicious), ImportMode.SKIP_DUPLICATES) }.exceptionOrNull()
        assertTrue(error is BackupException)
        assertTrue(error!!.message!!.contains("路径穿越"))
        assertEquals(0, db.noteDao().countAll())
    }

    @Test
    fun `absolute path entry is rejected`() = runTest {
        val malicious = buildZip {
            putNextEntry(ZipEntry("/etc/passwd"))
            write("x".toByteArray())
            closeEntry()
        }
        val error = runCatching { manager.import(ByteArrayInputStream(malicious), ImportMode.SKIP_DUPLICATES) }.exceptionOrNull()
        assertTrue(error is BackupException)
    }

    @Test
    fun `non zip input is rejected without touching database`() = runTest {
        seedLibrary()
        val error = runCatching {
            manager.import(ByteArrayInputStream("not a zip at all".toByteArray()), ImportMode.SKIP_DUPLICATES)
        }.exceptionOrNull()
        assertTrue(error is BackupException)
        assertEquals(2, db.noteDao().countAll())
        assertEquals(1, db.attachmentDao().countAll())
        assertEquals(1, db.folderDao().getAll().size)
    }

    @Test
    fun `missing manifest is rejected`() = runTest {
        val zip = buildZip {
            putNextEntry(ZipEntry(DATA_ENTRY))
            write("{}".toByteArray())
            closeEntry()
        }
        val error = runCatching { manager.import(ByteArrayInputStream(zip), ImportMode.SKIP_DUPLICATES) }.exceptionOrNull()
        assertTrue(error is BackupException)
        assertTrue(error!!.message!!.contains("manifest"))
    }

    @Test
    fun `malformed json is rejected`() = runTest {
        val zip = buildZip {
            putNextEntry(ZipEntry(MANIFEST_ENTRY))
            write("not json".toByteArray())
            closeEntry()
            putNextEntry(ZipEntry(DATA_ENTRY))
            write("{}".toByteArray())
            closeEntry()
        }
        val error = runCatching { manager.import(ByteArrayInputStream(zip), ImportMode.SKIP_DUPLICATES) }.exceptionOrNull()
        assertTrue(error is BackupException)
        assertEquals(0, db.noteDao().countAll())
    }

    @Test
    fun `preview counts duplicates without writing`() = runTest {
        seedLibrary()
        val bytes = exportBytes()
        val result = manager.readForPreview(ByteArrayInputStream(bytes))
        assertEquals(2, result.preview.duplicateNoteCount)
        assertEquals(1, result.preview.duplicateFolderCount)
        assertEquals(1, result.preview.duplicateTagCount)
        assertEquals(2, db.noteDao().countAll())
    }

    @Test
    fun `failed import after file copy leaves no partial data`() = runTest {
        seedLibrary()
        val bytes = exportBytes()
        // Corrupt only the attachment after the checksum phase by using a duplicate entry attack.
        val modified = buildZipFrom(bytes) { entries ->
            // Remove the original attachment and add a duplicate path with same name but wrong size;
            // duplicate path detection must reject before DB writes.
            entries.filterKeys { !it.startsWith(ATTACHMENT_PREFIX) } +
                ("attachments/" + entries.keys.first { it.startsWith(ATTACHMENT_PREFIX) }.substringAfterLast('/') to ByteArray(1))
        }
        val error = runCatching { manager.import(ByteArrayInputStream(modified), ImportMode.SKIP_DUPLICATES) }.exceptionOrNull()
        assertTrue(error is BackupException)
        assertEquals(2, db.noteDao().countAll())
        assertEquals("原始库应保持不变", 1, db.attachmentDao().countAll())
        assertEquals(1, db.folderDao().getAll().size)
    }

    @Test
    fun `export fails if an attachment file is missing instead of writing an incomplete backup`() = runTest {
        val seed = seedLibrary()
        store.fileFor(db.attachmentDao().getForNote(seed.noteId).single().fileName).delete()
        val error = runCatching { exportBytes() }.exceptionOrNull()
        assertTrue(error is BackupException)
        assertTrue(error!!.message!!.contains("附件文件缺失"))
    }

    @Test
    fun `single note markdown export is safe and readable`() = runTest {
        val note = repository.createNote("标题/含*非法字符", "正文 [[链接]]\n\n- 项目", now = 100)
        val detail = repository.getDetail(note.id)!!
        val md = SingleNoteExporter.buildMarkdown(detail, exportedAt = 200)
        assertTrue(md.startsWith("# 标题/含*非法字符"))
        assertTrue(md.contains("正文 [[链接]]"))
        assertTrue(md.contains("创建时间"))
        val fileName = SingleNoteExporter.fileNameFor(note.title, now = 200)
        assertTrue(fileName.endsWith(".md"))
        assertTrue(!fileName.contains("/") && !fileName.contains("*"))
    }

    @Test
    fun `unguessable filename avoids reserved names`() {
        // 1577836800000 is 2020-01-01 00:00 UTC; the stamp uses the device time zone.
        val expected = java.time.format.DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss")
            .withZone(java.time.ZoneId.systemDefault())
            .format(java.time.Instant.ofEpochMilli(1577836800000))
        assertEquals("笔记-$expected.md", SingleNoteExporter.fileNameFor("CON", 1577836800000))
        assertTrue(SingleNoteExporter.fileNameFor("...", 0).startsWith("笔记"))
    }

    // ------------------------------------------------------------- helpers

    private fun buildZip(block: ZipOutputStream.() -> Unit): ByteArray {
        val out = ByteArrayOutputStream()
        ZipOutputStream(out).use { it.block() }
        return out.toByteArray()
    }

    private fun buildZipFrom(bytes: ByteArray, transform: (Map<String, ByteArray>) -> Map<String, ByteArray>): ByteArray {
        val entries = readZip(bytes)
        val transformed = transform(entries)
        return buildZip {
            transformed.forEach { (name, content) ->
                putNextEntry(ZipEntry(name))
                write(content)
                closeEntry()
            }
        }
    }

    private fun rewriteZip(bytes: ByteArray, transform: (String, ByteArray) -> ByteArray?): ByteArray {
        val entries = readZip(bytes)
        return buildZip {
            entries.forEach { (name, content) ->
                val newContent = transform(name, content) ?: return@forEach
                putNextEntry(ZipEntry(name))
                write(newContent)
                closeEntry()
            }
        }
    }

    private fun readZip(bytes: ByteArray): LinkedHashMap<String, ByteArray> {
        val result = LinkedHashMap<String, ByteArray>()
        java.util.zip.ZipInputStream(ByteArrayInputStream(bytes)).use { zip ->
            var entry = zip.nextEntry
            while (entry != null) {
                if (!entry.isDirectory) {
                    result[entry.name] = zip.readBytes()
                }
                zip.closeEntry()
                entry = zip.nextEntry
            }
        }
        return result
    }
}
