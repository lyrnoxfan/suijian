package com.suijian.notes.ui.home

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.PushPin
import androidx.compose.material.icons.outlined.Archive
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.Sort
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.suijian.notes.domain.Folder
import com.suijian.notes.domain.Note
import com.suijian.notes.domain.NoteFilter
import com.suijian.notes.domain.SortOrder
import com.suijian.notes.domain.Tag
import com.suijian.notes.domain.displayTitle
import com.suijian.notes.ui.components.ConfirmationDialog
import com.suijian.notes.ui.components.EmptyState
import com.suijian.notes.ui.components.FilterChip
import com.suijian.notes.ui.components.InlineNotice
import com.suijian.notes.ui.components.NoteRow
import com.suijian.notes.ui.components.PrimaryButton
import com.suijian.notes.ui.components.SecondaryButton
import com.suijian.notes.ui.theme.Radii
import com.suijian.notes.ui.theme.Spacing
import com.suijian.notes.ui.theme.SuijianTheme
import com.suijian.notes.ui.theme.TouchTarget

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(
    viewModel: HomeViewModel,
    onOpenNote: (String) -> Unit,
    onNewNote: () -> Unit,
    onOpenSettings: () -> Unit,
    onOpenSearch: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val colors = SuijianTheme.colors
    val snackbarHost = remember { SnackbarHostState() }
    var sheet by remember { mutableStateOf<HomeSheet>(HomeSheet.None) }
    var sortMenu by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        viewModel.events.collect { event ->
            val result = snackbarHost.showSnackbar(
                message = event.message,
                actionLabel = if (event.undoAction != null) "撤销" else null,
                withDismissAction = event.undoAction != null,
            )
            if (result == SnackbarResult.ActionPerformed && event.undoAction != null) {
                viewModel.undo(event.undoAction)
            }
        }
    }

    Scaffold(
        modifier = modifier,
        containerColor = colors.background,
        snackbarHost = { SnackbarHost(snackbarHost) },
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(
                            "随笺",
                            style = MaterialTheme.typography.titleLarge,
                            color = colors.textPrimary,
                            modifier = Modifier.semantics { heading() },
                        )
                        if (state.activeFilterCount > 0 && !state.isSearching) {
                            Text(
                                text = listOfNotNull(
                                    state.selectedFolder?.let { "文件夹：${it.name}" },
                                    state.selectedTag?.let { "标签：#${it.name}" },
                                ).joinToString(" · "),
                                style = MaterialTheme.typography.bodySmall,
                                color = colors.textSecondary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                },
                actions = {
                    IconButton(onClick = onOpenSearch, modifier = Modifier.size(TouchTarget.min)) {
                        Icon(Icons.Outlined.Search, contentDescription = "搜索笔记")
                    }
                    Box {
                        IconButton(onClick = { sortMenu = true }, modifier = Modifier.size(TouchTarget.min)) {
                            Icon(Icons.Outlined.Sort, contentDescription = "排序方式")
                        }
                        DropdownMenu(expanded = sortMenu, onDismissRequest = { sortMenu = false }) {
                            SortOrder.entries.forEach { order ->
                                DropdownMenuItem(
                                    text = { Text(sortLabel(order) + if (state.sort == order) "  ✓" else "") },
                                    onClick = {
                                        viewModel.setSort(order)
                                        sortMenu = false
                                    },
                                )
                            }
                        }
                    }
                    IconButton(onClick = onOpenSettings, modifier = Modifier.size(TouchTarget.min)) {
                        Icon(Icons.Outlined.Settings, contentDescription = "设置")
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = colors.background),
                windowInsets = WindowInsets.statusBars,
            )
        },
        floatingActionButton = {
            FloatingActionButton(
                onClick = onNewNote,
                containerColor = colors.primary,
                contentColor = colors.onPrimary,
                shape = RoundedCornerShape(Radii.button),
                modifier = Modifier
                    .navigationBarsPadding()
                    .semantics { contentDescription = "新建笔记" },
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = Spacing.lg),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(Icons.Filled.Add, contentDescription = null, modifier = Modifier.size(20.dp))
                    Spacer(Modifier.width(Spacing.xs))
                    Text("新建", style = MaterialTheme.typography.labelLarge)
                }
            }
        },
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
        ) {
            FilterBar(
                state = state,
                onFilterChange = viewModel::setFilter,
                onFolderChange = viewModel::setFolder,
                onTagChange = viewModel::setTag,
                onManageFolders = { sheet = HomeSheet.FolderManager },
            )

            when {
                state.error != null -> EmptyState(
                    title = "笔记暂时无法显示",
                    description = state.error!!,
                    icon = Icons.Outlined.WarningAmber,
                    actionLabel = "重试",
                    onAction = viewModel::retry,
                )

                state.loading -> Box(
                    Modifier
                        .fillMaxWidth()
                        .padding(Spacing.xxxl),
                    contentAlignment = Alignment.Center,
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(20.dp),
                            strokeWidth = 2.dp,
                            color = colors.accent,
                        )
                        Spacer(Modifier.width(Spacing.md))
                        Text("正在读取笔记…", color = colors.textSecondary, style = MaterialTheme.typography.bodyMedium)
                    }
                }

                else -> NoteList(
                    state = state,
                    onOpenNote = onOpenNote,
                    onPin = viewModel::togglePinned,
                    onArchive = viewModel::archive,
                    onTrash = viewModel::moveToTrash,
                    onRestore = viewModel::restore,
                    onDeletePermanently = { sheet = HomeSheet.PermanentDelete(it) },
                    onNewNote = onNewNote,
                    onOpenSearch = onOpenSearch,
                )
            }
        }
    }

    when (val current = sheet) {
        HomeSheet.None -> Unit
        HomeSheet.FolderManager -> FolderManagerSheet(
            folders = state.folders,
            onDismiss = { sheet = HomeSheet.None },
            onCreate = viewModel::createFolder,
            onRename = viewModel::renameFolder,
            onDelete = { folder, trash -> viewModel.deleteFolder(folder, trash) },
            countNotes = viewModel::countNotesInFolder,
        )

        is HomeSheet.PermanentDelete -> {
            val note = current.note
            ConfirmationDialog(
                title = "永久删除这篇笔记？",
                message = "「${note.displayTitle}」及其图片附件将被永久删除，无法恢复。",
                confirmLabel = "永久删除",
                destructive = true,
                onConfirm = {
                    viewModel.permanentlyDelete(note)
                    sheet = HomeSheet.None
                },
                onDismiss = { sheet = HomeSheet.None },
            )
        }
    }
}

private sealed interface HomeSheet {
    data object None : HomeSheet
    data object FolderManager : HomeSheet
    data class PermanentDelete(val note: Note) : HomeSheet
}

@Composable
private fun FilterBar(
    state: HomeUiState,
    onFilterChange: (NoteFilter) -> Unit,
    onFolderChange: (String?) -> Unit,
    onTagChange: (String?) -> Unit,
    onManageFolders: () -> Unit,
) {
    val colors = SuijianTheme.colors
    Column(verticalArrangement = Arrangement.spacedBy(Spacing.xs)) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = Spacing.lg),
            horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
        ) {
            FilterChip(label = "全部", selected = state.filter == NoteFilter.ALL, onClick = { onFilterChange(NoteFilter.ALL) })
            FilterChip(label = "已归档", selected = state.filter == NoteFilter.ARCHIVED, onClick = { onFilterChange(NoteFilter.ARCHIVED) })
            FilterChip(label = "回收站", selected = state.filter == NoteFilter.TRASH, onClick = { onFilterChange(NoteFilter.TRASH) })
            if (state.filter == NoteFilter.ALL) {
                Surface(
                    modifier = Modifier
                        .heightIn(min = 40.dp)
                        .clip(RoundedCornerShape(Radii.pill))
                        .clickable(role = Role.Button, onClickLabel = "管理文件夹", onClick = onManageFolders),
                    shape = RoundedCornerShape(Radii.pill),
                    color = colors.surface,
                    border = androidx.compose.foundation.BorderStroke(1.dp, colors.border),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = Spacing.md, vertical = Spacing.sm),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            Icons.Outlined.Folder,
                            contentDescription = null,
                            modifier = Modifier.size(15.dp),
                            tint = colors.textSecondary,
                        )
                        Spacer(Modifier.width(Spacing.xs))
                        Text("文件夹", style = MaterialTheme.typography.labelLarge, color = colors.textSecondary)
                    }
                }
            }
        }

        if (state.filter == NoteFilter.ALL) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = Spacing.lg),
                horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
            ) {
                FilterChip(
                    label = "全部文件夹",
                    selected = state.folderId == null,
                    onClick = { onFolderChange(null) },
                )
                state.folders.forEach { folder ->
                    FilterChip(
                        label = folder.name,
                        selected = state.folderId == folder.id,
                        onClick = { onFolderChange(if (state.folderId == folder.id) null else folder.id) },
                    )
                }
                if (state.tags.isNotEmpty()) {
                    Box(
                        Modifier
                            .width(1.dp)
                            .heightIn(min = 20.dp)
                            .background(colors.border),
                    )
                    state.tags.forEach { tag ->
                        FilterChip(
                            label = "#${tag.name}",
                            selected = state.tagId == tag.id,
                            onClick = { onTagChange(if (state.tagId == tag.id) null else tag.id) },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun NoteList(
    state: HomeUiState,
    onOpenNote: (String) -> Unit,
    onPin: (Note) -> Unit,
    onArchive: (Note) -> Unit,
    onTrash: (Note) -> Unit,
    onRestore: (Note) -> Unit,
    onDeletePermanently: (Note) -> Unit,
    onNewNote: () -> Unit,
    onOpenSearch: () -> Unit,
) {
    val notes = state.visibleNotes
    if (notes.isEmpty()) {
        val content: @Composable () -> Unit = {
            when (state.filter) {
                NoteFilter.TRASH -> EmptyState(
                    title = "回收站是空的",
                    description = "删除的笔记会先来到这里，不会自动清空。你可以随时恢复它们。",
                    icon = Icons.Outlined.DeleteOutline,
                )
                NoteFilter.ARCHIVED -> EmptyState(
                    title = "还没有归档的笔记",
                    description = "归档用于收起暂时不用的笔记，与删除不同，笔记仍可随时查看。",
                    icon = Icons.Outlined.Archive,
                )
                NoteFilter.ALL -> if (state.folderId != null || state.tagId != null) {
                    EmptyState(
                        title = "这个筛选下没有笔记",
                        description = "当前筛选没有匹配内容。可以切换到「全部文件夹」或清除标签筛选。",
                        icon = Icons.Outlined.Folder,
                        actionLabel = "新建笔记",
                        onAction = onNewNote,
                    )
                } else {
                    EmptyState(
                        title = "还没有笔记",
                        description = "随手写下一句话，随笺会自动保存在本机。",
                        icon = Icons.Outlined.Description,
                        actionLabel = "新建第一篇笔记",
                        onAction = onNewNote,
                    )
                }
            }
        }
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(bottom = 80.dp),
            contentAlignment = Alignment.Center,
        ) { content() }
        return
    }

    val pinned = notes.filter { it.pinned && it.deletedAt == null }
    val unpinned = notes.filter { !it.pinned || it.deletedAt != null }
    val cutoff = System.currentTimeMillis() - 7L * 24 * 60 * 60 * 1000
    // When ordered by last edit, split into "recent" and older notes so long lists stay scannable.
    val (recent, older) = if (state.sort == SortOrder.UPDATED_DESC && state.filter == NoteFilter.ALL) {
        unpinned.partition { it.updatedAt >= cutoff }
    } else {
        unpinned to emptyList()
    }
    val listState = rememberLazyListState()
    LazyColumn(
        state = listState,
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(bottom = 96.dp, top = Spacing.xs),
    ) {
        if (state.filter == NoteFilter.TRASH) {
            item(key = "trash-notice") {
                Box(Modifier.padding(horizontal = Spacing.lg, vertical = Spacing.xs)) {
                    InlineNotice(
                        text = "回收站不会自动清空。恢复会回到原文件夹；永久删除不可撤销。",
                    )
                }
            }
        }
        if (pinned.isNotEmpty() && state.filter != NoteFilter.TRASH) {
            item(key = "pinned-header") {
                Row(
                    modifier = Modifier.padding(horizontal = Spacing.lg, vertical = Spacing.sm),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        Icons.Filled.PushPin,
                        contentDescription = null,
                        tint = colors().textTertiary,
                        modifier = Modifier.size(13.dp),
                    )
                    Spacer(Modifier.width(Spacing.xs))
                    Text(
                        "置顶",
                        style = MaterialTheme.typography.labelMedium,
                        color = colors().textTertiary,
                        fontWeight = FontWeight.Medium,
                    )
                }
            }
            items(pinned, key = { "pinned-${it.id}" }) { note ->
                NoteItem(
                    note = note,
                    tags = state.tagsByNote[note.id].orEmpty(),
                    filter = state.filter,
                    onOpenNote = onOpenNote,
                    onPin = onPin,
                    onArchive = onArchive,
                    onTrash = onTrash,
                    onRestore = onRestore,
                    onDeletePermanently = onDeletePermanently,
                )
            }
            if (recent.isNotEmpty()) {
                item(key = "recent-header") {
                    Text(
                        text = "最近编辑",
                        modifier = Modifier.padding(horizontal = Spacing.lg, vertical = Spacing.sm),
                        style = MaterialTheme.typography.labelMedium,
                        color = colors().textTertiary,
                        fontWeight = FontWeight.Medium,
                    )
                }
            }
        } else if (state.filter != NoteFilter.TRASH) {
            item(key = "recent-header") {
                Text(
                    text = when (state.sort) {
                        SortOrder.TITLE_ASC -> "按标题"
                        SortOrder.CREATED_DESC -> "按创建时间"
                        SortOrder.UPDATED_DESC -> "最近编辑"
                    },
                    modifier = Modifier.padding(horizontal = Spacing.lg, vertical = Spacing.sm),
                    style = MaterialTheme.typography.labelMedium,
                    color = colors().textTertiary,
                )
            }
        }
        items(recent, key = { "recent-${it.id}" }) { note ->
            NoteItem(
                note = note,
                tags = state.tagsByNote[note.id].orEmpty(),
                filter = state.filter,
                onOpenNote = onOpenNote,
                onPin = onPin,
                onArchive = onArchive,
                onTrash = onTrash,
                onRestore = onRestore,
                onDeletePermanently = onDeletePermanently,
            )
        }
        if (older.isNotEmpty()) {
            item(key = "older-header") {
                Text(
                    text = "更早",
                    modifier = Modifier.padding(horizontal = Spacing.lg, vertical = Spacing.sm),
                    style = MaterialTheme.typography.labelMedium,
                    color = colors().textTertiary,
                    fontWeight = FontWeight.Medium,
                )
            }
            items(older, key = { "older-${it.id}" }) { note ->
                NoteItem(
                    note = note,
                    tags = state.tagsByNote[note.id].orEmpty(),
                    filter = state.filter,
                    onOpenNote = onOpenNote,
                    onPin = onPin,
                    onArchive = onArchive,
                    onTrash = onTrash,
                    onRestore = onRestore,
                    onDeletePermanently = onDeletePermanently,
                )
            }
        }
    }
}

@Composable
private fun colors() = SuijianTheme.colors

@Composable
private fun NoteItem(
    note: Note,
    tags: List<Tag>,
    filter: NoteFilter,
    onOpenNote: (String) -> Unit,
    onPin: (Note) -> Unit,
    onArchive: (Note) -> Unit,
    onTrash: (Note) -> Unit,
    onRestore: (Note) -> Unit,
    onDeletePermanently: (Note) -> Unit,
) {
    val colors = SuijianTheme.colors
    var menuOpen by remember { mutableStateOf(false) }
    Box {
        NoteRow(
            note = note,
            tags = tags,
            onClick = { onOpenNote(note.id) },
            modifier = Modifier,
            trailing = {
                Box {
                    IconButton(
                        onClick = { menuOpen = true },
                        modifier = Modifier.size(TouchTarget.min),
                    ) {
                        Icon(
                            Icons.Outlined.MoreVert,
                            contentDescription = "更多操作：${note.displayTitle}",
                            tint = colors.textTertiary,
                        )
                    }
                    DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                        if (filter == NoteFilter.TRASH) {
                            DropdownMenuItem(
                                text = { Text("恢复到原文件夹") },
                                onClick = {
                                    menuOpen = false
                                    onRestore(note)
                                },
                            )
                            DropdownMenuItem(
                                text = { Text("永久删除…", color = colors.warning) },
                                onClick = {
                                    menuOpen = false
                                    onDeletePermanently(note)
                                },
                            )
                        } else {
                            DropdownMenuItem(
                                text = { Text(if (note.pinned) "取消置顶" else "置顶") },
                                onClick = {
                                    menuOpen = false
                                    onPin(note)
                                },
                            )
                            DropdownMenuItem(
                                text = { Text(if (note.archived) "取消归档" else "归档") },
                                onClick = {
                                    menuOpen = false
                                    onArchive(note)
                                },
                            )
                            DropdownMenuItem(
                                text = { Text("移到回收站", color = colors.warning) },
                                onClick = {
                                    menuOpen = false
                                    onTrash(note)
                                },
                            )
                        }
                    }
                }
            },
        )
    }
}

@Composable
private fun FolderManagerSheet(
    folders: List<Folder>,
    onDismiss: () -> Unit,
    onCreate: (String) -> Unit,
    onRename: (Folder, String) -> Unit,
    onDelete: (Folder, Boolean) -> Unit,
    countNotes: suspend (String) -> Int,
) {
    val colors = SuijianTheme.colors
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var newName by remember { mutableStateOf("") }
    var renaming by remember { mutableStateOf<Folder?>(null) }
    var deleting by remember { mutableStateOf<Folder?>(null) }
    var deleteCount by remember { mutableStateOf<Int?>(null) }
    var loadingCount by remember { mutableStateOf(false) }

    LaunchedEffect(deleting) {
        deleting?.let { folder ->
            loadingCount = true
            deleteCount = runCatching { countNotes(folder.id) }.getOrNull()
            loadingCount = false
        }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = colors.surface,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = Spacing.lg)
                .padding(bottom = Spacing.xxl),
            verticalArrangement = Arrangement.spacedBy(Spacing.md),
        ) {
            Text(
                "管理文件夹",
                style = MaterialTheme.typography.titleLarge,
                color = colors.textPrimary,
            )
            Row(verticalAlignment = Alignment.CenterVertically) {
                androidx.compose.material3.OutlinedTextField(
                    value = newName,
                    onValueChange = { newName = it },
                    modifier = Modifier.weight(1f),
                    placeholder = { Text("新文件夹名称") },
                    singleLine = true,
                    shape = RoundedCornerShape(Radii.field),
                )
                Spacer(Modifier.width(Spacing.sm))
                PrimaryButton(
                    text = "新建",
                    enabled = newName.isNotBlank(),
                    onClick = {
                        onCreate(newName.trim())
                        newName = ""
                    },
                )
            }
            if (folders.isEmpty()) {
                Text(
                    "还没有文件夹。创建后可以把笔记分类整理；删除文件夹不会删除笔记。",
                    style = MaterialTheme.typography.bodyMedium,
                    color = colors.textSecondary,
                )
            } else {
                folders.forEach { folder ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = TouchTarget.min),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            Icons.Outlined.Folder,
                            contentDescription = null,
                            tint = colors.textSecondary,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(Modifier.width(Spacing.sm))
                        Text(
                            folder.name,
                            modifier = Modifier.weight(1f),
                            style = MaterialTheme.typography.bodyLarge,
                            color = colors.textPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        TextButton(
                            onClick = { renaming = folder },
                            modifier = Modifier.heightIn(min = TouchTarget.min),
                        ) { Text("重命名", color = colors.textSecondary) }
                        TextButton(
                            onClick = { deleting = folder },
                            modifier = Modifier.heightIn(min = TouchTarget.min),
                        ) { Text("删除", color = colors.warning) }
                    }
                }
            }
        }
    }

    renaming?.let { folder ->
        RenameFolderDialog(
            folder = folder,
            onDismiss = { renaming = null },
            onConfirm = { name ->
                onRename(folder, name)
                renaming = null
            },
        )
    }

    deleting?.let { folder ->
        DeleteFolderDialog(
            folder = folder,
            count = deleteCount,
            loadingCount = loadingCount,
            onKeepNotes = {
                onDelete(folder, false)
                deleting = null
                deleteCount = null
            },
            onTrashNotes = {
                onDelete(folder, true)
                deleting = null
                deleteCount = null
            },
            onDismiss = {
                deleting = null
                deleteCount = null
            },
        )
    }
}

@Composable
private fun DeleteFolderDialog(
    folder: Folder,
    count: Int?,
    loadingCount: Boolean,
    onKeepNotes: () -> Unit,
    onTrashNotes: () -> Unit,
    onDismiss: () -> Unit,
) {
    val colors = SuijianTheme.colors
    val hasNotes = count != null && count > 0
    androidx.compose.material3.AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = colors.surfaceRaised,
        title = { Text("删除文件夹「${folder.name}」") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(Spacing.md)) {
                Text(
                    when {
                        loadingCount -> "正在统计文件夹中的笔记…"
                        count == null -> "无法读取该文件夹的笔记数量。删除文件夹本身不会删除笔记。"
                        count == 0 -> "这个文件夹没有笔记。删除后无法恢复文件夹名称。"
                        else -> "该文件夹中有 $count 篇笔记。删除文件夹前，请选择笔记的处理方式："
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    color = colors.textSecondary,
                )
                if (hasNotes) {
                    Surface(
                        shape = RoundedCornerShape(Radii.field),
                        color = colors.background,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable(onClick = onKeepNotes),
                    ) {
                        Column(Modifier.padding(Spacing.md)) {
                            Text("保留笔记，仅删除文件夹", fontWeight = FontWeight.Medium, color = colors.textPrimary)
                            Text(
                                "笔记会变成未归档状态，仍可在「全部」中找到。",
                                style = MaterialTheme.typography.bodySmall,
                                color = colors.textSecondary,
                            )
                        }
                    }
                    Surface(
                        shape = RoundedCornerShape(Radii.field),
                        color = colors.warningContainer,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable(onClick = onTrashNotes),
                    ) {
                        Column(Modifier.padding(Spacing.md)) {
                            Text("删除文件夹并把笔记移到回收站", fontWeight = FontWeight.Medium, color = colors.onWarningContainer)
                            Text(
                                "笔记可在回收站恢复，不会立即永久删除。",
                                style = MaterialTheme.typography.bodySmall,
                                color = colors.onWarningContainer,
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            if (!hasNotes) {
                TextButton(
                    onClick = onKeepNotes,
                    enabled = !loadingCount,
                    modifier = Modifier.heightIn(min = TouchTarget.min),
                ) {
                    Text("删除文件夹", color = colors.warning, fontWeight = FontWeight.SemiBold)
                }
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, modifier = Modifier.heightIn(min = TouchTarget.min)) {
                Text("取消", color = colors.textSecondary)
            }
        },
    )
}

@Composable
private fun RenameFolderDialog(folder: Folder, onDismiss: () -> Unit, onConfirm: (String) -> Unit) {
    var name by remember { mutableStateOf(folder.name) }
    androidx.compose.material3.AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("重命名文件夹") },
        text = {
            androidx.compose.material3.OutlinedTextField(
                value = name,
                onValueChange = { name = it },
                singleLine = true,
                label = { Text("名称") },
                shape = RoundedCornerShape(Radii.field),
            )
        },
        confirmButton = {
            TextButton(onClick = { onConfirm(name) }, enabled = name.isNotBlank()) { Text("保存") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("取消") } },
    )
}

fun sortLabel(order: SortOrder): String = when (order) {
    SortOrder.UPDATED_DESC -> "最近编辑"
    SortOrder.CREATED_DESC -> "创建时间"
    SortOrder.TITLE_ASC -> "标题"
}
