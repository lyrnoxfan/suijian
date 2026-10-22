package com.suijian.notes.ui.home

import com.suijian.notes.TestGraph
import com.suijian.notes.data.NoteRepository
import com.suijian.notes.data.SettingsRepository
import com.suijian.notes.data.db.AppDatabase
import com.suijian.notes.domain.NoteFilter
import com.suijian.notes.domain.SortOrder
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class HomeViewModelTest {

    private lateinit var db: AppDatabase
    private lateinit var repo: NoteRepository
    private lateinit var settings: SettingsRepository
    private val dispatcher = StandardTestDispatcher()

    @Before
    fun setUp() {
        Dispatchers.setMain(dispatcher)
        db = TestGraph.flowDatabase()
        repo = NoteRepository(db)
        settings = object : SettingsRepository(TestGraph.context()) {
            override val settings: kotlinx.coroutines.flow.Flow<com.suijian.notes.domain.AppSettings> =
                kotlinx.coroutines.flow.flowOf(com.suijian.notes.domain.AppSettings())
        }
    }

    @After
    fun tearDown() {
        db.close()
        Dispatchers.resetMain()
    }

    private fun vm() = HomeViewModel(
        repo,
        settings,
        TestGraph.attachmentStore(db, io = dispatcher),
        searchDebounceMs = 100,
    )

    /**
     * Room's invalidation tracker delivers on a background executor, so coroutine-test idle
     * advancement alone can observe one stale emission. Yield the real thread briefly and drain
     * the scheduler again; this mirrors waiting for the UI to recompose in production.
     */
    /**
     * Room runs flows and queries on its own executors, which the coroutine test scheduler cannot
     * drive. Give those threads real time to deliver invalidations, then drain suspended coroutines.
     */
    private fun kotlinx.coroutines.test.TestScope.settle() {
        repeat(4) {
            advanceUntilIdle()
            Thread.sleep(40)
        }
        advanceUntilIdle()
    }

    /**
     * Room's invalidation tracker hops to its own executor, which is not driven by the coroutine
     * test scheduler. Poll with real time (bounded) so assertions wait for the resulting emission
     * instead of depending on wall-clock luck.
     */
    private suspend fun kotlinx.coroutines.test.TestScope.awaitUntil(
        timeoutMs: Long = 3_000,
        message: String = "condition not met",
        condition: () -> Boolean,
    ) {
        val deadline = System.currentTimeMillis() + timeoutMs
        while (System.currentTimeMillis() < deadline) {
            advanceUntilIdle()
            if (condition()) return
            kotlinx.coroutines.delay(10)
            Thread.sleep(10)
        }
        throw AssertionError(message)
    }

    @Test
    fun `list reflects edits and filters`() = runTest(dispatcher) {
        val work = repo.createFolder("工作").getOrThrow()
        val a = repo.createNote("会议", "周一", folderId = work.id)
        val b = repo.createNote("购物", "牛奶")
        val viewModel = vm()
        settle()
        assertEquals(2, viewModel.uiState.value.notes.size)

        viewModel.setFolder(work.id)
        settle()
        assertEquals(listOf(a.id), viewModel.uiState.value.notes.map { it.id })

        viewModel.setFilter(NoteFilter.ARCHIVED)
        settle()
        assertTrue(viewModel.uiState.value.notes.isEmpty())

        viewModel.setFolder(null)
        viewModel.setFilter(NoteFilter.ALL)
        viewModel.setSort(SortOrder.TITLE_ASC)
        settle()
        // Title sorting is by Unicode code point (NOCASE for Latin), not pinyin.
        assertEquals(listOf(a.id, b.id), viewModel.uiState.value.notes.map { it.id })
    }

    @Test
    fun `trash then undo restores note`() = runTest(dispatcher) {
        val note = repo.createNote("误删", "内容")
        val viewModel = vm()
        settle()

        viewModel.moveToTrash(viewModel.uiState.value.notes.single())
        settle()
        assertTrue(viewModel.uiState.value.notes.isEmpty())
        assertEquals(1, viewModel.uiState.value.let { repo.observeNotes(NoteFilter.TRASH, null, null, SortOrder.UPDATED_DESC).first().size })

        viewModel.undo(HomeUndo.RestoreNote(note.id))
        awaitUntil(message = "undo should restore the note into the list") {
            viewModel.uiState.value.notes.size == 1
        }
        assertEquals("误删", viewModel.uiState.value.notes.single().title)
    }

    @Test
    fun `permanent delete requires trash and cleans files`() = runTest(dispatcher) {
        val note = repo.createNote("永久删除", "内容")
        val store = TestGraph.attachmentStore(db)
        val fileName = TestGraph.seedAttachmentFile(store, byteArrayOf(1, 2, 3))
        db.attachmentDao().insert(
            com.suijian.notes.data.db.AttachmentEntity(
                "a1", note.id, fileName, "image/png", 3, "hash", 1,
            ),
        )
        val viewModel = vm()
        settle()
        viewModel.permanentlyDelete(viewModel.uiState.value.notes.single())
        settle()
        // Live note is not hard-deleted.
        assertEquals(1, db.noteDao().countAll())

        repo.moveToTrash(note.id)
        settle()
        viewModel.setFilter(NoteFilter.TRASH)
        settle()
        viewModel.permanentlyDelete(viewModel.uiState.value.notes.single())
        settle()
        assertEquals(0, db.noteDao().countAll())
        assertTrue(!store.fileFor(fileName).exists())
    }

    @Test
    fun `search debounces and finds chinese text then clears`() = runTest(dispatcher) {
        val note = repo.createNote("项目", "明天评审设计稿")
        val viewModel = vm()
        settle()

        viewModel.setSearchQuery("评审")
        awaitUntil(message = "debounced search should return the matching note") {
            viewModel.uiState.value.searchResults.map { it.id } == listOf(note.id)
        }
        assertTrue(viewModel.uiState.value.isSearching)

        viewModel.clearSearch()
        settle()
        assertTrue(viewModel.uiState.value.searchResults.isEmpty())
        assertTrue(!viewModel.uiState.value.isSearching)
    }

    @Test
    fun `search no results gives empty state without error`() = runTest(dispatcher) {
        repo.createNote("笔记", "内容")
        val viewModel = vm()
        settle()
        viewModel.setSearchQuery("绝不存在的词")
        awaitUntil(message = "search should finish with an empty result, not an error") {
            !viewModel.uiState.value.searching && viewModel.uiState.value.searchQuery == "绝不存在的词"
        }
        assertTrue(viewModel.uiState.value.searchResults.isEmpty())
        assertEquals(null, viewModel.uiState.value.searchError)
        assertEquals("绝不存在的词", viewModel.uiState.value.searchQuery)
    }

    @Test
    fun `archive and unarchive move notes between views`() = runTest(dispatcher) {
        val note = repo.createNote("归档我", "内容")
        val viewModel = vm()
        settle()
        viewModel.archive(viewModel.uiState.value.notes.single())
        settle()
        assertTrue(viewModel.uiState.value.notes.isEmpty())
        viewModel.setFilter(NoteFilter.ARCHIVED)
        settle()
        assertEquals(listOf(note.id), viewModel.uiState.value.notes.map { it.id })
        viewModel.archive(viewModel.uiState.value.notes.single())
        settle()
        assertTrue(viewModel.uiState.value.notes.isEmpty())
    }

    @Test
    fun `folder creation and deletion keep notes`() = runTest(dispatcher) {
        val viewModel = vm()
        settle()
        viewModel.createFolder("资料")
        awaitUntil(message = "created folder should appear in the sidebar") {
            viewModel.uiState.value.folders.size == 1
        }
        val folder = viewModel.uiState.value.folders.single()
        val note = repo.createNote("归档笔记", "正文", folderId = folder.id)
        settle()
        viewModel.deleteFolder(folder, alsoTrashNotes = false)
        awaitUntil(message = "deleted folder should disappear from the folder list") {
            viewModel.uiState.value.folders.isEmpty()
        }
        assertEquals(null, repo.getNote(note.id)!!.folderId)
    }
}
