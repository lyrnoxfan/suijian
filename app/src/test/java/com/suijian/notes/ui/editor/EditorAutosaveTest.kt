package com.suijian.notes.ui.editor

import androidx.lifecycle.SavedStateHandle
import com.suijian.notes.TestGraph
import com.suijian.notes.data.FailingNoteRepository
import com.suijian.notes.data.db.AppDatabase
import com.suijian.notes.data.db.NoteEntity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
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

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class EditorAutosaveTest {

    private lateinit var db: AppDatabase
    private val dispatcher = StandardTestDispatcher()

    @Before
    fun setUp() {
        Dispatchers.setMain(dispatcher)
        db = TestGraph.database()
    }

    @After
    fun tearDown() {
        db.close()
        Dispatchers.resetMain()
    }

    private fun newEditor(
        repo: FailingNoteRepository = FailingNoteRepository(db),
        savedState: SavedStateHandle = SavedStateHandle(),
    ) = EditorViewModel(
        repository = repo,
        attachmentStore = TestGraph.attachmentStore(db),
        savedStateHandle = savedState,
        debounceMs = 600,
        dispatcher = dispatcher,
        ioDispatcher = dispatcher,
        clock = { dispatcher.scheduler.currentTime },
    )

    @Test
    fun `new note is not written until there is content`() = runTest(dispatcher) {
        val vm = newEditor()
        vm.flush()
        advanceUntilIdle()
        assertNull(vm.state.value.noteId)
        assertEquals(0, db.noteDao().countAll())
        assertTrue(vm.isEmpty())
    }

    @Test
    fun `typing triggers debounced save and reports saved only after write`() = runTest(dispatcher) {
        val vm = newEditor()
        vm.onTitleChanged("会议", 2)
        vm.onBodyChanged("明天十点", 4)
        runCurrent()
        // Immediately after edits, before debounce elapses, nothing should claim success.
        assertTrue(vm.state.value.saveStatus !is SaveStatus.Saved)
        advanceTimeBy(700)
        advanceUntilIdle()
        assertTrue(vm.state.value.saveStatus is SaveStatus.Saved)
        val id = vm.state.value.noteId
        assertNotNull(id)
        val stored = db.noteDao().getById(id!!)!!
        assertEquals("会议", stored.title)
        assertEquals("明天十点", stored.body)
    }

    @Test
    fun `leaving during debounce still flushes content`() = runTest(dispatcher) {
        val vm = newEditor()
        vm.onTitleChanged("立即保存", 4)
        vm.onBodyChanged("离开页面时的内容", 8)
        // No time advanced: debounce is still pending.
        advanceUntilIdle()
        vm.flush()
        advanceUntilIdle()
        val note = db.noteDao().getAllLive().single()
        assertEquals("离开页面时的内容", note.body)
        assertTrue(vm.state.value.saveStatus is SaveStatus.Saved)
    }

    @Test
    fun `rapid typing does not lose the last character`() = runTest(dispatcher) {
        val vm = newEditor()
        val text = StringBuilder()
        "快速输入不会丢字".forEachIndexed { index, _ ->
            text.append("快速输入不会丢字"[index])
            vm.onBodyChanged(text.toString(), text.length)
        }
        advanceTimeBy(650)
        advanceUntilIdle()
        val note = db.noteDao().getAllLive().single()
        assertEquals("快速输入不会丢字", note.body)
    }

    @Test
    fun `write failure is not reported as saved and retry persists content`() = runTest(dispatcher) {
        val repo = FailingNoteRepository(db, failWrites = true)
        val vm = newEditor(repo)
        vm.onTitleChanged("失败重试", 4)
        vm.onBodyChanged("重要内容", 4)
        advanceTimeBy(700)
        advanceUntilIdle()
        val status = vm.state.value.saveStatus
        assertTrue("expected Failed but was $status", status is SaveStatus.Failed)
        assertEquals(0, db.noteDao().countAll())
        // Draft remains in memory.
        assertEquals("重要内容", vm.state.value.body)

        repo.failWrites = false
        vm.retrySave()
        advanceUntilIdle()
        assertTrue(vm.state.value.saveStatus is SaveStatus.Saved)
        val stored = db.noteDao().getAllLive().single()
        assertEquals("重要内容", stored.body)
        assertEquals("失败重试", stored.title)
    }

    @Test
    fun `flush reports failure for navigation blocking`() = runTest(dispatcher) {
        val repo = FailingNoteRepository(db, failWrites = true)
        val vm = newEditor(repo)
        vm.onBodyChanged("草稿", 2)
        advanceUntilIdle()
        val confirmed = vm.flushAndAwait()
        advanceUntilIdle()
        assertFalse(confirmed)
        assertTrue(vm.state.value.saveStatus is SaveStatus.Failed)
    }

    @Test
    fun `undo and redo restore text`() = runTest(dispatcher) {
        val vm = newEditor()
        vm.onBodyChanged("第一版", 3)
        advanceTimeBy(800)
        advanceUntilIdle()
        vm.onBodyChanged("第一版，第二版", 8)
        advanceTimeBy(800)
        advanceUntilIdle()
        assertTrue(vm.state.value.canUndo)
        vm.undo()
        assertEquals("第一版", vm.state.value.body)
        assertTrue(vm.state.value.canRedo)
        vm.redo()
        assertEquals("第一版，第二版", vm.state.value.body)
    }

    @Test
    fun `existing note loads and process-death draft is restored`() = runTest(dispatcher) {
        val id = "note-persisted"
        db.noteDao().insert(
            NoteEntity(id, "已保存标题", "已保存正文", 1, 1, null),
        )
        val saved = SavedStateHandle(
            mapOf(
                "editor.noteId" to id,
                "editor.title" to "已保存标题",
                "editor.body" to "进程死亡前未写入的草稿",
                "editor.dirty" to true,
            ),
        )
        val vm = newEditor(savedState = saved)
        advanceTimeBy(700)
        advanceUntilIdle()
        assertEquals("进程死亡前未写入的草稿", vm.state.value.body)
        val stored = db.noteDao().getById(id)!!
        assertEquals("进程死亡前未写入的草稿", stored.body)
    }

    @Test
    fun `search query positions caret at first body match`() = runTest(dispatcher) {
        val id = "note-search"
        db.noteDao().insert(
            NoteEntity(id, "标题", "前缀，关键词在中间，后缀", 1, 1, null),
        )
        val vm = newEditor()
        vm.load(id, "关键词")
        advanceUntilIdle()
        assertEquals(3, vm.state.value.selectionStart)
        assertEquals(6, vm.state.value.selectionEnd)
    }

    @Test
    fun `deleting an existing empty note keeps empty body`() = runTest(dispatcher) {
        val id = "note-empty"
        db.noteDao().insert(NoteEntity(id, "", "", 1, 1, null))
        val vm = newEditor()
        vm.load(id)
        advanceUntilIdle()
        assertEquals("", vm.state.value.body)
        assertEquals("", vm.state.value.title)
    }

    @Test
    fun `long text with emoji and chinese saves without truncation`() = runTest(dispatcher) {
        val long = "😀".repeat(200) + "中文".repeat(5_000) + "\n" + "a".repeat(20_000)
        val vm = newEditor()
        vm.onBodyChanged(long, long.length)
        advanceTimeBy(700)
        advanceUntilIdle()
        val stored = db.noteDao().getAllLive().single()
        assertEquals(long.length, stored.body.length)
        assertEquals(long, stored.body)
    }
}
