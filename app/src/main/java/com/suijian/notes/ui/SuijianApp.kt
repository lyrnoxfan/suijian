package com.suijian.notes.ui

import android.content.Intent
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.suijian.notes.AppContainer
import com.suijian.notes.ui.backup.BackupScreen
import com.suijian.notes.ui.backup.BackupViewModel
import com.suijian.notes.ui.editor.EditorScreen
import com.suijian.notes.ui.editor.ShareExporter
import com.suijian.notes.ui.home.HomeScreen
import com.suijian.notes.ui.home.HomeViewModel
import com.suijian.notes.ui.search.SearchScreen
import com.suijian.notes.ui.search.SearchViewModel
import com.suijian.notes.ui.settings.SettingsScreen
import com.suijian.notes.ui.settings.SettingsViewModel
import com.suijian.notes.ui.share.ShareIntakeScreen
import com.suijian.notes.ui.share.ShareIntakeViewModel
import com.suijian.notes.ui.theme.SuijianTheme
import com.suijian.notes.ui.about.PrivacyScreen
import com.suijian.notes.ui.about.LicensesScreen
import android.net.Uri
import kotlinx.coroutines.launch

object Routes {
    const val HOME = "home"
    const val SEARCH = "search"
    const val SETTINGS = "settings"
    const val BACKUP = "backup"
    const val PRIVACY = "privacy"
    const val LICENSES = "licenses"
    const val SHARE_INTAKE = "share"
    const val EDITOR_NEW = "editor/new"
    const val EDITOR_PATTERN = "editor/{noteId}?query={query}"
    fun editor(noteId: String, query: String? = null): String =
        "editor/$noteId" + (query?.let { "?query=${Uri.encode(it)}" } ?: "")
}

@Composable
fun SuijianApp(
    container: AppContainer,
    shareIntent: Intent?,
    onShareIntentConsumed: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val navController = rememberNavController()
    val settings by container.settingsRepository.settings.collectAsStateWithLifecycle(
        initialValue = com.suijian.notes.domain.AppSettings(),
    )
    val homeViewModel: HomeViewModel = viewModel(factory = viewModelFactory {
        initializer {
            HomeViewModel(container.noteRepository, container.settingsRepository, container.attachmentStore)
        }
    })
    val folders by container.noteRepository.observeFolders().collectAsStateWithLifecycle(initialValue = emptyList())
    val shareExporter = remember(container) { ShareExporter(container.noteRepository) }
    val fontScope = androidx.compose.runtime.rememberCoroutineScope()
    val decreaseFont: () -> Unit = {
        val steps = com.suijian.notes.data.SettingsRepository.FONT_STEPS
        val current = settings.editorFontSizeSp
        val next = steps.lastOrNull { it < current } ?: steps.first()
        fontScope.launch { container.settingsRepository.setEditorFontSize(next) }
    }
    val increaseFont: () -> Unit = {
        val steps = com.suijian.notes.data.SettingsRepository.FONT_STEPS
        val current = settings.editorFontSizeSp
        val next = steps.firstOrNull { it > current } ?: steps.last()
        fontScope.launch { container.settingsRepository.setEditorFontSize(next) }
    }

    LaunchedEffect(shareIntent) {
        if (shareIntent != null) {
            navController.navigate(Routes.SHARE_INTAKE) { launchSingleTop = true }
        }
    }

    SuijianTheme(mode = settings.themeMode) {
        NavHost(
            navController = navController,
            startDestination = Routes.HOME,
            modifier = modifier,
        ) {
            composable(Routes.HOME) {
                HomeScreen(
                    viewModel = homeViewModel,
                    onOpenNote = { navController.navigate(Routes.editor(it)) },
                    onNewNote = { navController.navigate(Routes.EDITOR_NEW) },
                    onOpenSettings = { navController.navigate(Routes.SETTINGS) },
                    onOpenSearch = { navController.navigate(Routes.SEARCH) },
                )
            }

            composable(Routes.SEARCH) {
                val searchViewModel: SearchViewModel = viewModel(
                    factory = viewModelFactory {
                        initializer { SearchViewModel(container.noteRepository) }
                    },
                )
                SearchScreen(
                    viewModel = searchViewModel,
                    onBack = { navController.popBackStack() },
                    onOpenNote = { noteId, query ->
                        navController.navigate(Routes.editor(noteId, query))
                    },
                )
            }

            composable(Routes.EDITOR_NEW) {
                EditorScreen(
                    noteId = null,
                    initialQuery = null,
                    editorViewModelFactory = com.suijian.notes.ui.editor.EditorViewModel.factory(container),
                    editorFontSizeSp = settings.editorFontSizeSp,
                    folders = folders,
                    onBack = { navController.popBackStack() },
                    onOpenSettings = { navController.navigate(Routes.SETTINGS) },
                    shareExporter = shareExporter,
                    onFontDecrease = decreaseFont,
                    onFontIncrease = increaseFont,
                )
            }

            composable(
                route = Routes.EDITOR_PATTERN,
                arguments = listOf(
                    navArgument("noteId") { type = NavType.StringType },
                    navArgument("query") {
                        type = NavType.StringType
                        nullable = true
                        defaultValue = null
                    },
                ),
            ) { entry ->
                val noteId = entry.arguments?.getString("noteId")
                val query = entry.arguments?.getString("query")
                EditorScreen(
                    noteId = noteId,
                    initialQuery = query,
                    editorViewModelFactory = com.suijian.notes.ui.editor.EditorViewModel.factory(container),
                    editorFontSizeSp = settings.editorFontSizeSp,
                    folders = folders,
                    onBack = { navController.popBackStack() },
                    onOpenSettings = { navController.navigate(Routes.SETTINGS) },
                    shareExporter = shareExporter,
                    onFontDecrease = decreaseFont,
                    onFontIncrease = increaseFont,
                )
            }

            composable(Routes.SETTINGS) {
                val settingsViewModel: SettingsViewModel = viewModel(
                    factory = viewModelFactory {
                        initializer { SettingsViewModel(container.settingsRepository) }
                    },
                )
                SettingsScreen(
                    viewModel = settingsViewModel,
                    onBack = { navController.popBackStack() },
                    onOpenBackup = { navController.navigate(Routes.BACKUP) },
                    onOpenPrivacy = { navController.navigate(Routes.PRIVACY) },
                    onOpenLicenses = { navController.navigate(Routes.LICENSES) },
                )
            }

            composable(Routes.BACKUP) {
                val backupViewModel: BackupViewModel = viewModel(
                    factory = viewModelFactory {
                        initializer { BackupViewModel(container.backupManager) }
                    },
                )
                BackupScreen(
                    viewModel = backupViewModel,
                    onBack = { navController.popBackStack() },
                )
            }

            composable(Routes.PRIVACY) {
                PrivacyScreen(onBack = { navController.popBackStack() })
            }

            composable(Routes.LICENSES) {
                LicensesScreen(onBack = { navController.popBackStack() })
            }

            composable(Routes.SHARE_INTAKE) {
                val shareViewModel: ShareIntakeViewModel = viewModel(
                    factory = viewModelFactory {
                        initializer { ShareIntakeViewModel(container) }
                    },
                )
                LaunchedEffect(Unit) {
                    shareViewModel.handle(shareIntent)
                    onShareIntentConsumed()
                }
                ShareIntakeScreen(
                    viewModel = shareViewModel,
                    onOpenNote = { noteId ->
                        navController.navigate(Routes.editor(noteId)) {
                            popUpTo(Routes.SHARE_INTAKE) { inclusive = true }
                        }
                    },
                    onCancel = {
                        navController.popBackStack(Routes.HOME, inclusive = false)
                    },
                )
            }
        }
    }
}
