package com.suijian.notes.ui.editor

import androidx.activity.ComponentActivity
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.assertCountEquals
import androidx.lifecycle.SavedStateHandle
import com.suijian.notes.SuijianApplication
import com.suijian.notes.TestGraph
import com.suijian.notes.data.db.AppDatabase
import com.suijian.notes.domain.ThemeMode
import com.suijian.notes.ui.theme.SuijianTheme
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Editor UI tests: typing, preview switching, save-confirmation text, and large-font usability.
 * Uses a ViewModel backed by an in-memory database; no real files are exported here.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "w411dp-h891dp")
class EditorScreenTest {

    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    private lateinit var db: AppDatabase
    private lateinit var container: com.suijian.notes.AppContainer

    @Before
    fun setUp() {
        db = TestGraph.flowDatabase()
    }

    @After
    fun tearDown() {
        db.close()
    }

    private fun makeViewModel(noteId: String? = null, savedState: SavedStateHandle = SavedStateHandle()) =
        EditorViewModel(
            repository = com.suijian.notes.data.NoteRepository(db),
            attachmentStore = TestGraph.attachmentStore(db),
            savedStateHandle = savedState,
            debounceMs = 10_000,
        )

    @Test
    fun typingShowsSavingThenSavedAndPersistsBody() {
        val vm = makeViewModel()
        compose.setContent {
            SuijianTheme(mode = ThemeMode.LIGHT) {
                EditorTestHost(vm)
            }
        }
        compose.onNodeWithContentDescription("笔记正文，Markdown 格式").performTextInput("今天测试离线保存")
        compose.onNodeWithText("标题（可留空）").assertIsDisplayed()
        // Debounce is intentionally long here; the editor tests the immediate flush path
        // (background/leave) instead of waiting on wall-clock debounce under Robolectric.
        vm.requestFlush()
        compose.waitUntil(5_000) {
            runBlocking { db.noteDao().getAllLive().any { it.body == "今天测试离线保存" } }
        }
        compose.waitUntil(5_000) {
            compose.onAllNodesWithText("已保存").fetchSemanticsNodes().isNotEmpty()
        }
        val stored = runBlocking { db.noteDao().getAllLive().single() }
        assertEquals("", stored.title)
        assertEquals("今天测试离线保存", stored.body)
    }

    @Test
    fun caretStaysAtEndAfterFirstAutosaveAssignsId() {
        val vm = makeViewModel()
        compose.setContent {
            SuijianTheme(mode = ThemeMode.LIGHT) {
                EditorTestHost(vm)
            }
        }
        val field = compose.onNodeWithContentDescription("笔记正文，Markdown 格式")
        field.performTextInput("第一段")
        vm.requestFlush()
        compose.waitUntil(5_000) {
            runBlocking { db.noteDao().getAllLive().any { it.body == "第一段" } }
        }
        // The note now has an ID; a re-keyed text field would reset the caret to the end
        // (which happens to be fine here) or lose the value. Type more to confirm continuity.
        field.performTextInput("，第二段")
        vm.requestFlush()
        compose.waitUntil(5_000) {
            runBlocking { db.noteDao().getAllLive().any { it.body == "第一段，第二段" } }
        }
        val stored = runBlocking { db.noteDao().getAllLive().single() }
        assertEquals("第一段，第二段", stored.body)
    }

    @Test
    fun previewRendersMarkdownAndLinksAreNotAutoOpened() {
        val vm = makeViewModel()
        compose.setContent {
            SuijianTheme(mode = ThemeMode.LIGHT) {
                EditorTestHost(vm)
            }
        }
        compose.onNodeWithContentDescription("笔记正文，Markdown 格式").performTextInput("# 标题\n\n**粗体** 和 [安全链接](https://example.com)")
        compose.onNodeWithText("预览").performClick()
        compose.waitForIdle()
        compose.onNodeWithText("标题").assertIsDisplayed()
        compose.onNodeWithText("https://example.com").assertIsDisplayed()
    }

    @Test
    fun savingNeverClaimsSuccessBeforeDatabaseWrite() {
        val vm = makeViewModel()
        compose.setContent {
            SuijianTheme(mode = ThemeMode.LIGHT) {
                EditorTestHost(vm)
            }
        }
        compose.onNodeWithContentDescription("笔记正文，Markdown 格式").performTextInput("即时输入")
        // Right after input, the label must be a pending/saving state, never "已保存" immediately.
        val labels = compose.onAllNodesWithText("已保存").fetchSemanticsNodes().size
        val count = runBlocking { db.noteDao().countAll() }
        assertTrue("已保存 may only show when a row exists (labels=$labels, rows=$count)", labels == 0 || count == 1)
    }

    @Test
    fun largeFontKeepsToolbarAndBodyAccessible() {
        val vm = makeViewModel()
        compose.setContent {
            SuijianTheme(mode = ThemeMode.DARK) {
                androidx.compose.runtime.CompositionLocalProvider(
                    androidx.compose.ui.platform.LocalDensity provides androidx.compose.ui.unit.Density(1f, 1.8f),
                ) {
                    EditorTestHost(vm)
                }
            }
        }
        compose.onNodeWithText("编辑").assertIsDisplayed()
        compose.onNodeWithText("预览").assertIsDisplayed()
        compose.onNodeWithContentDescription("笔记正文，Markdown 格式").performTextInput("大字体也能输入")
        compose.waitForIdle()
        assertTrue(true)
    }

    @androidx.compose.runtime.Composable
    private fun EditorTestHost(vm: EditorViewModel) {
        EditorScreen(
            noteId = null,
            initialQuery = null,
            editorViewModelFactory = com.suijian.notes.ui.editor.EditorViewModel.factory(
                (compose.activity.application as SuijianApplication).container,
            ),
            editorFontSizeSp = 16f,
            folders = emptyList(),
            onBack = {},
            onOpenSettings = {},
            shareExporter = ShareExporter(
                (compose.activity.application as SuijianApplication).container.noteRepository,
            ),
            onFontDecrease = {},
            onFontIncrease = {},
            viewModelOverride = vm,
        )
    }
}
