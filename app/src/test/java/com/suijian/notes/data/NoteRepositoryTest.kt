package com.suijian.notes.data

import com.suijian.notes.TestGraph
import com.suijian.notes.data.db.AppDatabase
import com.suijian.notes.data.db.AttachmentEntity
import com.suijian.notes.data.db.FolderEntity
import com.suijian.notes.data.db.NoteEntity
import com.suijian.notes.data.db.NoteTagCrossRef
import com.suijian.notes.data.db.TagEntity
import com.suijian.notes.domain.NoteFilter
import com.suijian.notes.domain.displayTitle
import com.suijian.notes.domain.SortOrder
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class NoteRepositoryTest {

    private lateinit var db: AppDatabase
    private lateinit var repo: NoteRepository

    @Before
    fun setUp() {
        db = TestGraph.database()
        repo = TestGraph.repository(db)
    }

    @After
    fun tearDown() {
        db.close()
    }

    @Test
    fun `create and update note persists fields`() = runTest {
        val created = repo.createNote("买菜", "牛奶和鸡蛋", now = 1_000)
        assertEquals("买菜", created.title)
        assertEquals("牛奶和鸡蛋", created.body)
        assertEquals(1_000, created.createdAt)

        val updated = repo.updateNote(created.id, "买菜", "牛奶、鸡蛋和面包", null, now = 2_000)
        assertNotNull(updated)
        assertEquals("牛奶、鸡蛋和面包", updated!!.body)
        assertEquals(2_000, updated.updatedAt)
        assertEquals(1_000, updated.createdAt)
    }

    @Test
    fun `empty title is allowed and displays as untitled`() = runTest {
        val note = repo.createNote("", "只有正文")
        assertEquals("无标题", repo.getNote(note.id)!!.displayTitle)
    }

    @Test
    fun `pin archive trash restore flow keeps data`() = runTest {
        val note = repo.createNote("事项", "内容")
        repo.setPinned(note.id, true)
        assertTrue(repo.getNote(note.id)!!.pinned)

        repo.setArchived(note.id, true)
        assertTrue(repo.getNote(note.id)!!.archived)

        val archived = repo.observeNotes(NoteFilter.ARCHIVED, null, null, SortOrder.UPDATED_DESC).first()
        assertTrue(archived.any { it.id == note.id })

        repo.moveToTrash(note.id)
        val trashed = repo.getNote(note.id)!!
        assertNotNull(trashed.deletedAt)
        assertFalse(trashed.pinned)
        assertFalse(trashed.archived)
        assertTrue(repo.observeNotes(NoteFilter.ALL, null, null, SortOrder.UPDATED_DESC).first().none { it.id == note.id })

        assertTrue(repo.restoreFromTrash(note.id))
        val restored = repo.getNote(note.id)!!
        assertNull(restored.deletedAt)
        assertFalse(restored.pinned)
        assertFalse(restored.archived)
    }

    @Test
    fun `permanent delete only works on trashed notes`() = runTest {
        val note = repo.createNote("保留", "不能直接硬删除")
        assertFalse(repo.deletePermanently(note.id))
        assertNotNull(repo.getNote(note.id))

        repo.moveToTrash(note.id)
        assertTrue(repo.deletePermanently(note.id))
        assertNull(repo.getNote(note.id))
    }

    @Test
    fun `folder relationship and filters`() = runTest {
        val work = repo.createFolder("工作").getOrThrow()
        val life = repo.createFolder("生活").getOrThrow()
        val a = repo.createNote("周报", "本周进展", folderId = work.id)
        val b = repo.createNote("购物", "水果", folderId = life.id)
        repo.createNote("无文件夹", "零散内容")

        val workNotes = repo.observeNotes(NoteFilter.ALL, work.id, null, SortOrder.UPDATED_DESC).first()
        assertEquals(listOf(a.id), workNotes.map { it.id })

        val all = repo.observeNotes(NoteFilter.ALL, null, null, SortOrder.UPDATED_DESC).first()
        assertEquals(3, all.size)
        assertEquals("工作", all.first { it.id == a.id }.folderName)
        assertEquals(life.id, b.folderId)
    }

    @Test
    fun `folder names are unique and validated`() = runTest {
        repo.createFolder("资料").getOrThrow()
        assertTrue(repo.createFolder("资料").isFailure)
        assertTrue(repo.createFolder("   ").isFailure)
        assertTrue(repo.createFolder("x".repeat(61)).isFailure)
    }

    @Test
    fun `delete folder keeping notes unfiles them`() = runTest {
        val folder = repo.createFolder("临时").getOrThrow()
        val note = repo.createNote("保留的笔记", "正文", folderId = folder.id)
        repo.deleteFolderKeepingNotes(folder.id)
        assertNull(repo.getNote(note.id)!!.folderId)
    }

    @Test
    fun `delete folder and trash notes moves notes to trash`() = runTest {
        val folder = repo.createFolder("临时").getOrThrow()
        val note = repo.createNote("随文件夹删除", "正文", folderId = folder.id)
        repo.deleteFolderAndTrashNotes(folder.id)
        assertNotNull(repo.getNote(note.id)!!.deletedAt)
    }

    @Test
    fun `tags link and unlink without deleting note`() = runTest {
        val note = repo.createNote("标签测试", "正文")
        val tag = repo.addTagToNote(note.id, "生活").getOrThrow()
        assertEquals("生活", tag.name)
        assertEquals(1, repo.getTagNames(note.id).size)

        // Same tag name reuses the existing tag.
        val same = repo.addTagToNote(note.id, "生活").getOrThrow()
        assertEquals(tag.id, same.id)

        val filtered = repo.observeNotes(NoteFilter.ALL, null, tag.id, SortOrder.UPDATED_DESC).first()
        assertEquals(1, filtered.size)

        repo.removeTagFromNote(note.id, tag.id)
        assertTrue(repo.getTagNames(note.id).isEmpty())
        assertNotNull(repo.getNote(note.id))
    }

    @Test
    fun `deleting a tag does not delete the note`() = runTest {
        val note = repo.createNote("保留", "正文")
        val tag = repo.addTagToNote(note.id, "待办").getOrThrow()
        repo.deleteTag(tag.id)
        assertNull(db.tagDao().getById(tag.id))
        assertNotNull(repo.getNote(note.id))
    }

    @Test
    fun `search covers chinese title body folder and tags`() = runTest {
        val folder = repo.createFolder("会议记录").getOrThrow()
        val a = repo.createNote("项目计划", "下周一与设计团队评审", folderId = folder.id)
        val b = repo.createNote("购物清单", "苹果、香蕉和牛奶")
        repo.addTagToNote(b.id, "生活用品")

        assertEquals(listOf(a.id), repo.search("设计").map { it.id })
        assertEquals(listOf(a.id), repo.search("会议记录").map { it.id })
        assertEquals(listOf(b.id), repo.search("生活用品").map { it.id })
        assertEquals(listOf(b.id), repo.search("牛奶").map { it.id })
        assertTrue(repo.search("不存在的关键词").isEmpty())
    }

    @Test
    fun `search treats like wildcards literally`() = runTest {
        val a = repo.createNote("折扣", "省 100% 的方法")
        repo.createNote("普通", "没有任何符号")
        assertEquals(listOf(a.id), repo.search("100%").map { it.id })
        assertTrue(repo.search("%").map { it.id } == listOf(a.id))
        assertTrue(repo.search("_").isEmpty())
    }

    @Test
    fun `search is case insensitive for latin text`() = runTest {
        val note = repo.createNote("Kotlin Notes", "Jetpack Compose")
        assertEquals(listOf(note.id), repo.search("kotlin notes").map { it.id })
        assertEquals(listOf(note.id), repo.search("COMPOSE").map { it.id })
    }

    @Test
    fun `sorting by created and title works`() = runTest {
        val first = repo.createNote("Bravo", "x", now = 3_000)
        val second = repo.createNote("alpha", "y", now = 1_000)
        val third = repo.createNote("Charlie", "z", now = 2_000)

        val byCreated = repo.observeNotes(NoteFilter.ALL, null, null, SortOrder.CREATED_DESC).first()
        assertEquals(listOf(first.id, third.id, second.id), byCreated.map { it.id })

        val byTitle = repo.observeNotes(NoteFilter.ALL, null, null, SortOrder.TITLE_ASC).first()
        assertEquals(listOf(second.id, first.id, third.id), byTitle.map { it.id })
    }

    @Test
    fun `trash is never auto cleared and survives listing`() = runTest {
        val note = repo.createNote("待保留", "正文")
        repo.moveToTrash(note.id)
        repeat(3) {
            val trash = repo.observeNotes(NoteFilter.TRASH, null, null, SortOrder.UPDATED_DESC).first()
            assertEquals(1, trash.size)
        }
        assertNotNull(db.noteDao().getTrashed(note.id))
    }

    @Test
    fun `folder deletion sets note folder to null through foreign key`() = runTest {
        val folder = repo.createFolder("会删除").getOrThrow()
        val id = "note-1"
        db.noteDao().insert(
            NoteEntity(id, "标题", "正文", 1, 1, folder.id),
        )
        db.folderDao().delete(folder.id)
        assertNull(db.noteDao().getById(id)!!.folderId)
    }

    @Test
    fun `attachment rows cascade when note is permanently deleted`() = runTest {
        val note = repo.createNote("带图", "正文")
        val store = TestGraph.attachmentStore(db)
        val fileName = TestGraph.seedAttachmentFile(store, byteArrayOf(1, 2, 3))
        db.attachmentDao().insert(
            AttachmentEntity("att-1", note.id, fileName, "image/png", 3, "abc", 1),
        )
        repo.moveToTrash(note.id)
        repositoryDelete(note.id)
        assertTrue(db.attachmentDao().getForNote(note.id).isEmpty())
    }

    @Test
    fun `restore falls back to no folder when original folder was deleted`() = runTest {
        val folder = repo.createFolder("会消失").getOrThrow()
        val note = repo.createNote("笔记", "正文", folderId = folder.id)
        repo.moveToTrash(note.id)
        repo.deleteFolderKeepingNotes(folder.id)
        repo.restoreFromTrash(note.id)
        assertNull(repo.getNote(note.id)!!.folderId)
    }

    private suspend fun repositoryDelete(id: String) {
        repo.deletePermanently(id)
    }
}
