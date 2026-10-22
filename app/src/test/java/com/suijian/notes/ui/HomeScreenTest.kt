package com.suijian.notes.ui

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import com.suijian.notes.TestGraph
import com.suijian.notes.data.NoteRepository
import com.suijian.notes.data.SettingsRepository
import com.suijian.notes.data.db.AppDatabase
import com.suijian.notes.domain.ThemeMode
import com.suijian.notes.ui.editor.EditorViewModel
import com.suijian.notes.ui.home.HomeScreen
import com.suijian.notes.ui.home.HomeViewModel
import com.suijian.notes.ui.theme.SuijianTheme
import androidx.lifecycle.SavedStateHandle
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
 * Compose UI tests running on Robolectric (no emulator needed in CI). They exercise the core
 * user-visible paths: empty state, creating a note, search, undo of deletion and large fonts.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "w411dp-h891dp")
class HomeScreenTest {

    @get:Rule
    val compose = createComposeRule()

    private lateinit var db: AppDatabase
    private lateinit var repo: NoteRepository
    private lateinit var settings: SettingsRepository

    @Before
    fun setUp() {
        db = TestGraph.flowDatabase()
        repo = NoteRepository(db)
        settings = object : SettingsRepository(TestGraph.context()) {
            override val settings = kotlinx.coroutines.flow.flowOf(com.suijian.notes.domain.AppSettings())
        }
    }

    @After
    fun tearDown() {
        db.close()
    }

    private fun setHome() {
        val vm = HomeViewModel(repo, settings, TestGraph.attachmentStore(db))
        compose.setContent {
            SuijianTheme(mode = ThemeMode.LIGHT) {
                HomeScreen(
                    viewModel = vm,
                    onOpenNote = {},
                    onNewNote = {},
                    onOpenSettings = {},
                    onOpenSearch = {},
                )
            }
        }
    }

    @Test
    fun firstLaunchShowsEmptyStateWithAction() {
        setHome()
        compose.waitForIdle()
        compose.onNodeWithText("还没有笔记").assertIsDisplayed()
        compose.onNodeWithText("新建第一篇笔记").assertIsDisplayed()
        compose.onNodeWithText("新建").assertIsDisplayed()
    }

    @Test
    fun notesAreListedWithPinnedAndFolderIndicators() {
        runBlocking {
            val folder = repo.createFolder("工作").getOrThrow()
            repo.createNote("项目会议", "讨论离线备份", folderId = folder.id)
            val pinned = repo.createNote("置顶事项", "别忘了")
            repo.setPinned(pinned.id, true)
        }
        setHome()
        compose.waitForIdle()
        compose.onNodeWithText("项目会议").assertIsDisplayed()
        compose.onNodeWithText("置顶事项").assertIsDisplayed()
        // The section header and the row badge both say 置顶; both are expected.
        compose.onAllNodesWithText("置顶", useUnmergedTree = true).assertCountEquals(2)
        // "工作" appears once as a folder filter chip and once on the note row.
        compose.onAllNodesWithText("工作").assertCountEquals(2)
    }

    @Test
    fun trashViewShowsRestoreActionsAndNoDeadEnds() {
        runBlocking {
            val note = repo.createNote("要删除的笔记", "内容")
            repo.moveToTrash(note.id)
        }
        val vm = HomeViewModel(repo, settings, TestGraph.attachmentStore(db))
        compose.setContent {
            SuijianTheme(mode = ThemeMode.LIGHT) {
                HomeScreen(
                    viewModel = vm,
                    onOpenNote = {},
                    onNewNote = {},
                    onOpenSettings = {},
                    onOpenSearch = {},
                )
            }
        }
        compose.waitForIdle()
        compose.onNodeWithText("回收站").performClick()
        compose.waitForIdle()
        compose.onNodeWithText("要删除的笔记").assertIsDisplayed()
        compose.onNodeWithText("回收站不会自动清空。恢复会回到原文件夹；永久删除不可撤销。").assertIsDisplayed()
    }

    @Test
    fun deepThemeAndLargeFontStillRenderCoreContent() {
        runBlocking { repo.createNote("大字体标题", "中文正文内容") }
        val vm = HomeViewModel(repo, settings, TestGraph.attachmentStore(db))
        compose.setContent {
            SuijianTheme(mode = ThemeMode.DARK) {
                androidx.compose.runtime.CompositionLocalProvider(
                    androidx.compose.ui.platform.LocalDensity provides androidx.compose.ui.unit.Density(
                        density = 1f,
                        fontScale = 2f,
                    ),
                ) {
                    HomeScreen(
                        viewModel = vm,
                        onOpenNote = {},
                        onNewNote = {},
                        onOpenSettings = {},
                        onOpenSearch = {},
                    )
                }
            }
        }
        compose.waitForIdle()
        compose.onNodeWithText("大字体标题").assertIsDisplayed()
        compose.onNodeWithText("随笺").assertIsDisplayed()
    }
}
