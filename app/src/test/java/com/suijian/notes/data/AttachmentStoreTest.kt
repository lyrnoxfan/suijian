package com.suijian.notes.data

import android.net.Uri
import com.suijian.notes.TestGraph
import com.suijian.notes.data.db.AppDatabase
import com.suijian.notes.data.db.AttachmentEntity
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class AttachmentStoreTest {

    private lateinit var db: AppDatabase
    private lateinit var store: AttachmentStore
    private lateinit var repository: NoteRepository

    @Before
    fun setUp() {
        TestGraph.clearAttachments()
        db = TestGraph.database()
        store = TestGraph.attachmentStore(db)
        repository = TestGraph.repository(db)
    }

    @After
    fun tearDown() {
        db.close()
        TestGraph.clearAttachments()
    }

    private fun uriFor(bytes: ByteArray, name: String = "photo.png"): Uri {
        val file = File(TestGraph.context().cacheDir, name)
        file.writeBytes(bytes)
        return Uri.fromFile(file)
    }

    @Test
    fun `import image copies into private storage and records hash`() = runTest {
        val note = repository.createNote("带图", "正文")
        val bytes = byteArrayOf(1, 2, 3, 4, 5)
        val result = store.importImage(note.id, uriFor(bytes))
        val attachment = result.getOrThrow()
        val file = store.fileFor(attachment)
        assertTrue(file.isFile)
        assertTrue(file.absolutePath.startsWith(TestGraph.context().filesDir.absolutePath))
        assertEquals(bytes.size.toLong(), attachment.sizeBytes)
        assertEquals(AttachmentStore.sha256(bytes), attachment.sha256)
        assertEquals(1, db.attachmentDao().getForNote(note.id).size)
    }

    @Test
    fun `non image files are rejected without creating rows`() = runTest {
        val note = repository.createNote("笔记", "正文")
        val txt = uriFor("hello".toByteArray(), "notes.txt")
        val result = store.importImage(note.id, txt)
        assertTrue(result.isFailure)
        assertNull(result.exceptionOrNull()?.message?.let { if (it.contains("不是图片")) null else it })
        assertTrue(db.attachmentDao().getForNote(note.id).isEmpty())
    }

    @Test
    fun `removing attachment deletes row and file`() = runTest {
        val note = repository.createNote("带图", "正文")
        val attachment = store.importImage(note.id, uriFor(byteArrayOf(9, 9))).getOrThrow()
        val file = store.fileFor(attachment)
        assertTrue(file.exists())
        store.deleteAttachment(attachment.id)
        assertFalse(file.exists())
        assertTrue(store.getForNote(note.id).isEmpty())
    }

    @Test
    fun `shared files are not deleted while another row references them`() = runTest {
        val a = repository.createNote("A", "")
        val b = repository.createNote("B", "")
        val bytes = byteArrayOf(7, 7, 7)
        val first = store.importImage(a.id, uriFor(bytes, "a.png")).getOrThrow()
        // Simulate dedup/shared reference by pointing a second row at the same physical file.
        db.attachmentDao().insert(
            AttachmentEntity("shared", b.id, first.fileName, first.mimeType, first.sizeBytes, first.sha256, 1),
        )
        store.deleteAttachment(first.id)
        assertTrue(store.fileFor(first).exists())

        // Files with no remaining reference are cleaned up explicitly.
        db.attachmentDao().delete("shared")
        store.cleanupOrphanFiles()
        assertFalse(store.fileFor(first).exists())
    }

    @Test
    fun `orphan cleanup keeps referenced files`() = runTest {
        val note = repository.createNote("保留", "")
        val attachment = store.importImage(note.id, uriFor(byteArrayOf(1))).getOrThrow()
        store.cleanupOrphanFiles()
        assertTrue(store.fileFor(attachment).exists())
    }

    @Test
    fun `database failure during import cleans up copied file`() = runTest {
        val note = repository.createNote("带图", "")
        // Use a closed database to force the insert to fail after the file is written.
        db.close()
        val result = store.importImage(note.id, uriFor(byteArrayOf(1, 2, 3)))
        assertTrue(result.isFailure)
        val files = File(TestGraph.context().filesDir, "attachments").listFiles()?.filter { it.isFile } ?: emptyList()
        assertTrue("partial attachment files must be removed on failure", files.isEmpty())
        // Re-establish database for tearDown.
        db = TestGraph.database()
    }

    @Test
    fun `oversized image is rejected`() = runTest {
        val note = repository.createNote("大图", "")
        val big = ByteArray(1024)
        val result = store.importImage(note.id, uriFor(big, "big.png"), maxBytes = 100)
        assertTrue(result.isFailure)
        assertTrue(db.attachmentDao().getForNote(note.id).isEmpty())
    }
}
