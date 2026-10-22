package com.suijian.notes.ui.editor

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Redo
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.PushPin
import androidx.compose.material.icons.outlined.Archive
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.TextDecrease
import androidx.compose.material.icons.outlined.TextIncrease
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.EditNote
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material.icons.outlined.Label
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.suijian.notes.domain.Attachment
import com.suijian.notes.domain.Folder
import com.suijian.notes.domain.NoteFilter
import com.suijian.notes.domain.displayTitle
import com.suijian.notes.ui.components.AttachmentStrip
import com.suijian.notes.ui.components.ConfirmationDialog
import com.suijian.notes.ui.components.InlineNotice
import com.suijian.notes.ui.components.MarkdownPreview
import com.suijian.notes.ui.components.PrimaryButton
import com.suijian.notes.ui.components.SecondaryButton
import com.suijian.notes.ui.components.formatBytes
import com.suijian.notes.ui.theme.Radii
import com.suijian.notes.ui.theme.Spacing
import com.suijian.notes.ui.theme.SuijianTheme
import com.suijian.notes.ui.theme.TouchTarget
import com.suijian.notes.util.LinkPolicy
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun EditorScreen(
    noteId: String?,
    initialQuery: String?,
    editorViewModelFactory: androidx.lifecycle.ViewModelProvider.Factory,
    editorFontSizeSp: Float,
    folders: List<Folder>,
    onBack: () -> Unit,
    onOpenSettings: () -> Unit,
    shareExporter: ShareExporter,
    onFontDecrease: () -> Unit,
    onFontIncrease: () -> Unit,
    modifier: Modifier = Modifier,
    viewModelOverride: EditorViewModel? = null,
) {
    val viewModel: EditorViewModel = viewModelOverride ?: viewModel(
        key = "editor-${noteId ?: "new"}",
        factory = editorViewModelFactory,
    )
    val state by viewModel.state.collectAsStateWithLifecycle()
    val colors = SuijianTheme.colors
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val snackbar = remember { SnackbarHostState() }
    var mode by remember { mutableStateOf(EditorMode.EDIT) }
    var menuOpen by remember { mutableStateOf(false) }
    var showTagDialog by remember { mutableStateOf(false) }
    var showFolderDialog by remember { mutableStateOf(false) }
    var showDiscardDialog by remember { mutableStateOf(false) }
    var showMoreAttachments by remember { mutableStateOf(false) }
    var pendingLeave by remember { mutableStateOf<(() -> Unit)?>(null) }

    LaunchedEffect(noteId, initialQuery) {
        if (noteId != null) viewModel.load(noteId, initialQuery)
    }

    LaunchedEffect(Unit) {
        viewModel.events.collect { event ->
            snackbar.showSnackbar(event.message)
        }
    }

    // Flush immediately when the editor goes to the background (home, app switch, lock).
    // The editor ViewModel survives navigation, so it can complete the write after disposal.
    val lifecycleOwner = androidx.lifecycle.compose.LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner, viewModel) {
        val observer = androidx.lifecycle.LifecycleEventObserver { _, event ->
            if (event == androidx.lifecycle.Lifecycle.Event.ON_STOP) {
                viewModel.requestFlush()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            // Covers back navigation and screen disposal as well.
            viewModel.requestFlush()
        }
    }

    val imagePicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia(),
    ) { uri: Uri? ->
        if (uri != null) viewModel.addAttachment(uri)
    }

    val exportLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("text/markdown"),
    ) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            val payload = shareExporter.exportContent(state.noteId ?: return@launch)
            if (payload == null) {
                snackbar.showSnackbar("导出失败：找不到这篇笔记")
                return@launch
            }
            val written = runCatching {
                context.contentResolver.openOutputStream(uri)?.use { out ->
                    out.write(payload.second.toByteArray(Charsets.UTF_8))
                } ?: error("无法打开所选位置")
            }
            snackbar.showSnackbar(
                if (written.isSuccess) "已导出 Markdown 文件" else "导出失败：无法写入所选位置，请重试",
            )
        }
    }

    // Flush pending edits when leaving the editor for any reason.
    val leave: (() -> Unit) -> Unit = remember(viewModel) {
        { action ->
            scope.launch {
                val ok = viewModel.flushAndAwait()
                if (ok) action() else pendingLeave = action
            }
        }
    }

    BackHandler(enabled = true) {
        if (mode == EditorMode.PREVIEW) mode = EditorMode.EDIT
        else if (viewModel.isEmpty() && state.noteId == null) onBack()
        else leave(onBack)
    }

    Scaffold(
        modifier = modifier,
        containerColor = colors.background,
        snackbarHost = { SnackbarHost(snackbar) },
        topBar = {
            TopAppBar(
                navigationIcon = {
                    IconButton(
                        onClick = {
                            if (viewModel.isEmpty() && state.noteId == null) onBack() else leave(onBack)
                        },
                        modifier = Modifier.size(TouchTarget.min),
                    ) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "返回笔记列表")
                    }
                },
                title = {
                    SaveStatusLabel(state.saveStatus, state.isNew)
                },
                actions = {
                    IconButton(
                        onClick = viewModel::undo,
                        enabled = state.canUndo,
                        modifier = Modifier.size(TouchTarget.min),
                    ) { Icon(Icons.AutoMirrored.Filled.Undo, contentDescription = "撤销") }
                    IconButton(
                        onClick = viewModel::redo,
                        enabled = state.canRedo,
                        modifier = Modifier.size(TouchTarget.min),
                    ) { Icon(Icons.AutoMirrored.Filled.Redo, contentDescription = "重做") }
                    Box {
                        IconButton(onClick = { menuOpen = true }, modifier = Modifier.size(TouchTarget.min)) {
                            Icon(Icons.Outlined.MoreVert, contentDescription = "更多笔记操作")
                        }
                        NoteMenu(
                            expanded = menuOpen,
                            inTrash = state.inTrash,
                            pinned = state.pinned,
                            archived = state.archived,
                            onDismiss = { menuOpen = false },
                            onPin = { menuOpen = false; viewModel.setPinned(!state.pinned) },
                            onArchive = { menuOpen = false; viewModel.setArchived(!state.archived) },
                            onFolder = { menuOpen = false; showFolderDialog = true },
                            onTag = { menuOpen = false; showTagDialog = true },
                            onCopy = {
                                menuOpen = false
                                copyToClipboard(context, state.title, state.body)
                                scope.launch { snackbar.showSnackbar("正文已复制") }
                            },
                            onShare = {
                                menuOpen = false
                                scope.launch {
                                    viewModel.flush()
                                    shareExporter.shareNote(context, state.title, state.body)
                                }
                            },
                            onExport = {
                                menuOpen = false
                                scope.launch {
                                    viewModel.flush()
                                    exportLauncher.launch(shareExporter.suggestedFileName(state.title))
                                }
                            },
                            onTrash = {
                                menuOpen = false
                                scope.launch {
                                    viewModel.moveToTrash()
                                    onBack()
                                }
                            },
                        )
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = colors.background),
                windowInsets = WindowInsets.statusBars,
            )
        },
        bottomBar = {
            EditorBottomBar(
                mode = mode,
                onModeChange = { mode = it },
                onAddImage = {
                    imagePicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                },
                onTag = { showTagDialog = true },
                onFolder = { showFolderDialog = true },
                onFontDecrease = onFontDecrease,
                onFontIncrease = onFontIncrease,
                fontSizeSp = editorFontSizeSp,
                attachmentCount = state.attachments.size,
                onShowAttachments = { showMoreAttachments = true },
            )
        },
    ) { padding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .imePadding(),
        ) {
            when {
                state.loading -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(color = colors.accent, strokeWidth = 2.dp)
                }

                state.loadError != null -> Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(Spacing.xl),
                    verticalArrangement = Arrangement.spacedBy(Spacing.md),
                ) {
                    InlineNotice(text = state.loadError!!, warning = true)
                    SecondaryButton("返回笔记列表", onClick = onBack)
                }

                state.inTrash -> Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(Spacing.xl),
                    verticalArrangement = Arrangement.spacedBy(Spacing.md),
                ) {
                    InlineNotice(
                        text = "这篇笔记在回收站中，无法编辑。请先回到列表恢复它。",
                        warning = true,
                    )
                    SecondaryButton("返回笔记列表", onClick = onBack)
                }

                mode == EditorMode.PREVIEW -> PreviewPane(
                    state = state,
                    fontSizeSp = editorFontSizeSp,
                    modifier = Modifier.fillMaxSize(),
                    onOpenLink = { raw ->
                        handleLink(context, raw) { message ->
                            scope.launch { snackbar.showSnackbar(message) }
                        }
                    },
                    onOpenAttachment = { id ->
                        val attachment = state.attachments.firstOrNull { it.id == id }
                        if (attachment != null) {
                            shareExporter.openAttachment(context, viewModel.attachmentFile(attachment), attachment)
                        } else {
                            scope.launch { snackbar.showSnackbar("这条图片引用已不存在，可能已被移除。") }
                        }
                    },
                )

                else -> EditPane(
                    state = state,
                    fontSizeSp = editorFontSizeSp,
                    onTitleChange = viewModel::onTitleChanged,
                    onBodyChange = viewModel::onBodyChanged,
                    onOpenAttachment = { attachment ->
                        shareExporter.openAttachment(context, viewModel.attachmentFile(attachment), attachment)
                    },
                    folders = folders,
                    onFolderClick = { showFolderDialog = true },
                    onTagClick = { showTagDialog = true },
                    modifier = Modifier.fillMaxSize(),
                )
            }

            if (state.saveStatus is SaveStatus.Failed) {
                SaveFailureBanner(
                    message = (state.saveStatus as SaveStatus.Failed).message,
                    onRetry = viewModel::retrySave,
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .navigationBarsPadding()
                        .padding(Spacing.lg),
                )
            }
        }
    }

    if (showTagDialog) {
        TagDialog(
            existingTags = state.tags,
            onAdd = viewModel::addTag,
            onRemove = viewModel::removeTag,
            onDeleteTag = viewModel::deleteTag,
            onDismiss = { showTagDialog = false },
        )
    }

    if (showFolderDialog) {
        FolderPickerDialog(
            folders = folders,
            selectedId = state.folderId,
            onSelect = { folder ->
                viewModel.setFolder(folder?.id, folder?.name)
                showFolderDialog = false
            },
            onDismiss = { showFolderDialog = false },
        )
    }

    if (showMoreAttachments) {
        AttachmentListDialog(
            attachments = state.attachments,
            onOpen = { shareExporter.openAttachment(context, viewModel.attachmentFile(it), it) },
            onRemove = { attachment -> viewModel.removeAttachment(attachment.id) },
            onDismiss = { showMoreAttachments = false },
        )
    }

    pendingLeave?.let { action ->
        ConfirmationDialog(
            title = "保存失败，仍要离开吗？",
            message = "内容尚未写入本地数据库。离开可能丢失未保存的修改。你可以先重试保存，或复制正文后再离开。",
            confirmLabel = "仍然离开",
            destructive = true,
            onConfirm = {
                pendingLeave = null
                action()
            },
            onDismiss = {
                pendingLeave = null
                viewModel.retrySave()
            },
            dismissLabel = "留下重试",
        )
    }
}

private enum class EditorMode { EDIT, PREVIEW }

@Composable
private fun SaveStatusLabel(status: SaveStatus, isNew: Boolean) {
    val colors = SuijianTheme.colors
    Row(verticalAlignment = Alignment.CenterVertically) {
        when (status) {
            SaveStatus.Idle -> {
                Text(
                    if (isNew) "尚未保存" else "已保存",
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.textSecondary,
                )
            }
            SaveStatus.Pending -> {
                Icon(
                    Icons.Outlined.Schedule,
                    contentDescription = null,
                    tint = colors.textSecondary,
                    modifier = Modifier.size(13.dp),
                )
                Spacer(Modifier.width(Spacing.xs))
                Text("正在保存…", style = MaterialTheme.typography.bodySmall, color = colors.textSecondary)
            }
            SaveStatus.Saving -> {
                CircularProgressIndicator(
                    modifier = Modifier.size(12.dp),
                    strokeWidth = 1.5.dp,
                    color = colors.accent,
                )
                Spacer(Modifier.width(Spacing.xs))
                Text("正在保存…", style = MaterialTheme.typography.bodySmall, color = colors.textSecondary)
            }
            is SaveStatus.Saved -> {
                Icon(
                    Icons.Outlined.CheckCircle,
                    contentDescription = null,
                    tint = colors.success,
                    modifier = Modifier.size(13.dp),
                )
                Spacer(Modifier.width(Spacing.xs))
                Text("已保存", style = MaterialTheme.typography.bodySmall, color = colors.textSecondary)
            }
            is SaveStatus.Failed -> {
                Icon(
                    Icons.Outlined.ErrorOutline,
                    contentDescription = null,
                    tint = colors.warning,
                    modifier = Modifier.size(13.dp),
                )
                Spacer(Modifier.width(Spacing.xs))
                Text("保存失败", style = MaterialTheme.typography.bodySmall, color = colors.warning)
            }
        }
    }
}

@Composable
private fun SaveFailureBanner(message: String, onRetry: () -> Unit, modifier: Modifier = Modifier) {
    InlineNotice(
        text = message,
        warning = true,
        actionLabel = "重试",
        onAction = onRetry,
        modifier = modifier,
    )
}

@Composable
private fun EditPane(
    state: EditorUiState,
    fontSizeSp: Float,
    onTitleChange: (String, Int) -> Unit,
    onBodyChange: (String, Int) -> Unit,
    onOpenAttachment: (Attachment) -> Unit,
    folders: List<Folder>,
    onFolderClick: () -> Unit,
    onTagClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = SuijianTheme.colors
    // Keyed to the composition, not to state.noteId: the first autosave of a brand-new note
    // assigns an ID, and re-keying here would move the caret to the end mid-typing.
    var titleValue by remember {
        mutableStateOf(TextFieldValue(state.title, TextRange(state.title.length)))
    }
    var bodyValue by remember {
        mutableStateOf(
            TextFieldValue(
                state.body,
                selection = if (state.selectionRequest > 0) {
                    TextRange(
                        state.selectionStart.coerceIn(0, state.body.length),
                        state.selectionEnd.coerceIn(0, state.body.length),
                    )
                } else TextRange(state.body.length),
            ),
        )
    }
    val bodyFocus = remember { FocusRequester() }

    // Keep local fields in sync when the ViewModel changes text externally (undo/redo/load).
    // User typing already keeps them in sync and preserves the cursor.
    LaunchedEffect(state.title) {
        if (state.title != titleValue.text && state.saveStatus !is SaveStatus.Pending) {
            titleValue = titleValue.copy(
                text = state.title,
                selection = TextRange(titleValue.selection.start.coerceAtMost(state.title.length)),
            )
        }
    }
    LaunchedEffect(state.contentRevision, state.selectionRequest) {
        if (state.selectionRequest > 0) {
            // Explicit navigation or undo/redo: place the caret and focus the body.
            val start = state.selectionStart.coerceIn(0, state.body.length)
            val end = state.selectionEnd.coerceIn(start, state.body.length)
            bodyValue = TextFieldValue(state.body, TextRange(start, end))
            bodyFocus.requestFocus()
        } else if (state.body != bodyValue.text) {
            // Loaded from disk or restored: update text without stealing focus.
            val caret = bodyValue.selection.start.coerceAtMost(state.body.length)
            bodyValue = TextFieldValue(state.body, TextRange(caret))
        }
    }

    Column(modifier = modifier.verticalScroll(rememberScrollState())) {
        MetaChips(
            folderName = state.folderName,
            tags = state.tags.map { it.name },
            onFolderClick = onFolderClick,
            onTagClick = onTagClick,
        )
        BasicTextField(
            value = titleValue,
            onValueChange = { new ->
                titleValue = new
                onTitleChange(new.text, new.selection.start)
            },
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = Spacing.xl, vertical = Spacing.sm)
                .semantics { heading() },
            textStyle = TextStyle(
                fontSize = (fontSizeSp + 7).sp,
                lineHeight = (fontSizeSp + 15).sp,
                fontWeight = FontWeight.SemiBold,
                color = colors.textPrimary,
            ),
            cursorBrush = SolidColor(colors.primary),
            decorationBox = { inner ->
                if (titleValue.text.isEmpty()) {
                    Text(
                        "标题（可留空）",
                        fontSize = (fontSizeSp + 7).sp,
                        color = colors.textTertiary,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
                inner()
            },
        )
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = Spacing.xl)
                .heightIn(min = 0.5.dp)
                .background(colors.border),
        )
        BasicTextField(
            value = bodyValue,
            onValueChange = { new ->
                bodyValue = new
                onBodyChange(new.text, new.selection.start)
            },
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = Spacing.xl, vertical = Spacing.md)
                .focusRequester(bodyFocus)
                .semantics { contentDescription = "笔记正文，Markdown 格式" }
                .heightIn(min = 240.dp),
            textStyle = TextStyle(
                fontSize = fontSizeSp.sp,
                lineHeight = (fontSizeSp + 10).sp,
                color = colors.textPrimary,
            ),
            cursorBrush = SolidColor(colors.primary),
            decorationBox = { inner ->
                if (bodyValue.text.isEmpty()) {
                    Text(
                        "开始记录…支持 Markdown：# 标题、**粗体**、- 列表、- [ ] 任务",
                        fontSize = fontSizeSp.sp,
                        lineHeight = (fontSizeSp + 10).sp,
                        color = colors.textTertiary,
                    )
                }
                inner()
            },
        )
        AttachmentStrip(
            attachments = state.attachments,
            onOpen = onOpenAttachment,
            modifier = Modifier.padding(horizontal = Spacing.xl, vertical = Spacing.sm),
        )
        Spacer(Modifier.padding(bottom = Spacing.xxl))
    }
}

@Composable
private fun MetaChips(
    folderName: String?,
    tags: List<String>,
    onFolderClick: () -> Unit,
    onTagClick: () -> Unit,
) {
    val colors = SuijianTheme.colors
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = Spacing.lg, vertical = Spacing.sm),
        horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        MetaChip(
            icon = Icons.Outlined.Folder,
            text = folderName ?: "选择文件夹",
            onClick = onFolderClick,
        )
        MetaChip(
            icon = Icons.Outlined.Label,
            text = if (tags.isEmpty()) "添加标签" else tags.joinToString(" ") { "#$it" },
            onClick = onTagClick,
        )
    }
}

@Composable
private fun MetaChip(icon: androidx.compose.ui.graphics.vector.ImageVector, text: String, onClick: () -> Unit) {
    val colors = SuijianTheme.colors
    Surface(
        shape = RoundedCornerShape(Radii.pill),
        color = colors.surface,
        border = androidx.compose.foundation.BorderStroke(1.dp, colors.border),
        modifier = Modifier
            .heightIn(min = 36.dp)
            .clip(RoundedCornerShape(Radii.pill))
            .clickable(onClick = onClick),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = Spacing.md, vertical = Spacing.xs),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(icon, contentDescription = null, tint = colors.textSecondary, modifier = Modifier.size(14.dp))
            Spacer(Modifier.width(Spacing.xs))
            Text(
                text,
                style = MaterialTheme.typography.bodySmall,
                color = colors.textSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun PreviewPane(
    state: EditorUiState,
    fontSizeSp: Float,
    modifier: Modifier = Modifier,
    onOpenLink: (String) -> Unit,
    onOpenAttachment: (String) -> Unit,
) {
    val colors = SuijianTheme.colors
    Column(modifier = modifier.verticalScroll(rememberScrollState())) {
        if (state.title.isNotBlank()) {
            Text(
                text = state.title,
                modifier = Modifier.padding(horizontal = Spacing.xl, vertical = Spacing.lg),
                style = MaterialTheme.typography.headlineSmall,
                color = colors.textPrimary,
            )
        }
        MarkdownPreview(
            markdown = state.body,
            baseFontSizeSp = fontSizeSp,
            onOpenLink = onOpenLink,
            onImageClick = onOpenAttachment,
            modifier = Modifier.padding(horizontal = Spacing.xl, vertical = Spacing.md),
        )
        if (state.attachments.isNotEmpty()) {
            Spacer(Modifier.size(Spacing.md))
            Text(
                "附件",
                modifier = Modifier.padding(horizontal = Spacing.xl),
                style = MaterialTheme.typography.labelMedium,
                color = colors.textTertiary,
            )
            AttachmentStrip(
                attachments = state.attachments,
                onOpen = { onOpenAttachment(it.id) },
                modifier = Modifier.padding(horizontal = Spacing.xl, vertical = Spacing.sm),
            )
        }
        Spacer(Modifier.padding(bottom = Spacing.xxxl))
    }
}

@Composable
private fun EditorBottomBar(
    mode: EditorMode,
    onModeChange: (EditorMode) -> Unit,
    onAddImage: () -> Unit,
    onTag: () -> Unit,
    onFolder: () -> Unit,
    onFontDecrease: () -> Unit,
    onFontIncrease: () -> Unit,
    fontSizeSp: Float,
    attachmentCount: Int,
    onShowAttachments: () -> Unit,
) {
    val colors = SuijianTheme.colors
    Surface(
        color = colors.surface,
        tonalElevation = 0.dp,
        shadowElevation = 2.dp,
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .imePadding()
                .padding(horizontal = Spacing.sm, vertical = Spacing.xs),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            ModeButton(
                selected = mode == EditorMode.EDIT,
                icon = Icons.Outlined.EditNote,
                label = "编辑",
                onClick = { onModeChange(EditorMode.EDIT) },
            )
            ModeButton(
                selected = mode == EditorMode.PREVIEW,
                icon = Icons.Outlined.Visibility,
                label = "预览",
                onClick = { onModeChange(EditorMode.PREVIEW) },
            )
            Spacer(Modifier.weight(1f))
            IconButton(onClick = onAddImage, modifier = Modifier.size(TouchTarget.min)) {
                Icon(Icons.Outlined.Image, contentDescription = "插入图片", tint = colors.textSecondary)
            }
            if (attachmentCount > 0) {
                IconButton(onClick = onShowAttachments, modifier = Modifier.size(TouchTarget.min)) {
                    Icon(Icons.Outlined.Download, contentDescription = "查看附件（$attachmentCount）", tint = colors.textSecondary)
                }
            }
            IconButton(onClick = onTag, modifier = Modifier.size(TouchTarget.min)) {
                Icon(Icons.Outlined.Label, contentDescription = "管理标签", tint = colors.textSecondary)
            }
            IconButton(onClick = onFolder, modifier = Modifier.size(TouchTarget.min)) {
                Icon(Icons.Outlined.Folder, contentDescription = "移动到文件夹", tint = colors.textSecondary)
            }
            IconButton(
                onClick = onFontDecrease,
                enabled = fontSizeSp > com.suijian.notes.data.SettingsRepository.MIN_FONT_SIZE,
                modifier = Modifier.size(TouchTarget.min),
            ) {
                Icon(Icons.Outlined.TextDecrease, contentDescription = "减小编辑器文字", tint = colors.textSecondary)
            }
            Text(
                fontSizeSp.toInt().toString(),
                style = MaterialTheme.typography.bodySmall,
                color = colors.textTertiary,
                modifier = Modifier.semantics { contentDescription = "当前字号 ${fontSizeSp.toInt()} sp" },
            )
            IconButton(
                onClick = onFontIncrease,
                enabled = fontSizeSp < com.suijian.notes.data.SettingsRepository.MAX_FONT_SIZE,
                modifier = Modifier.size(TouchTarget.min),
            ) {
                Icon(Icons.Outlined.TextIncrease, contentDescription = "增大编辑器文字", tint = colors.textSecondary)
            }
        }
    }
}

@Composable
private fun ModeButton(
    selected: Boolean,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    onClick: () -> Unit,
) {
    val colors = SuijianTheme.colors
    Surface(
        shape = RoundedCornerShape(Radii.button),
        color = if (selected) colors.primaryContainer else androidx.compose.ui.graphics.Color.Transparent,
        modifier = Modifier
            .heightIn(min = TouchTarget.min)
            .clip(RoundedCornerShape(Radii.button))
            .clickable(onClick = onClick)
            .padding(horizontal = Spacing.sm),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = Spacing.sm, vertical = Spacing.sm),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                icon,
                contentDescription = null,
                tint = if (selected) colors.onPrimaryContainer else colors.textSecondary,
                modifier = Modifier.size(18.dp),
            )
            Spacer(Modifier.width(Spacing.xs))
            Text(
                label,
                style = MaterialTheme.typography.labelLarge,
                color = if (selected) colors.onPrimaryContainer else colors.textSecondary,
                fontWeight = if (selected) FontWeight.Medium else FontWeight.Normal,
            )
        }
    }
}

@Composable
private fun NoteMenu(
    expanded: Boolean,
    inTrash: Boolean,
    pinned: Boolean,
    archived: Boolean,
    onDismiss: () -> Unit,
    onPin: () -> Unit,
    onArchive: () -> Unit,
    onFolder: () -> Unit,
    onTag: () -> Unit,
    onCopy: () -> Unit,
    onShare: () -> Unit,
    onExport: () -> Unit,
    onTrash: () -> Unit,
) {
    val colors = SuijianTheme.colors
    DropdownMenu(expanded = expanded, onDismissRequest = onDismiss) {
        if (!inTrash) {
            DropdownMenuItem(text = { Text(if (pinned) "取消置顶" else "置顶") }, onClick = onPin)
            DropdownMenuItem(
                text = { Text(if (archived) "取消归档" else "归档") },
                onClick = onArchive,
            )
            DropdownMenuItem(text = { Text("移动到文件夹…") }, onClick = onFolder)
            DropdownMenuItem(text = { Text("标签…") }, onClick = onTag)
        }
        DropdownMenuItem(text = { Text("复制正文") }, onClick = onCopy)
        DropdownMenuItem(text = { Text("分享笔记") }, onClick = onShare)
        DropdownMenuItem(text = { Text("导出为 Markdown…") }, onClick = onExport)
        if (!inTrash) {
            DropdownMenuItem(
                text = { Text("移到回收站", color = colors.warning) },
                onClick = onTrash,
            )
        }
    }
}

@Composable
private fun TagDialog(
    existingTags: List<com.suijian.notes.domain.Tag>,
    onAdd: (String) -> Unit,
    onRemove: (String) -> Unit,
    onDeleteTag: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    val colors = SuijianTheme.colors
    var input by remember { mutableStateOf("") }
    androidx.compose.material3.AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = colors.surfaceRaised,
        title = { Text("标签") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(Spacing.md)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    androidx.compose.material3.OutlinedTextField(
                        value = input,
                        onValueChange = { input = it },
                        modifier = Modifier.weight(1f),
                        placeholder = { Text("例如：工作") },
                        singleLine = true,
                        shape = RoundedCornerShape(Radii.field),
                    )
                    Spacer(Modifier.width(Spacing.sm))
                    PrimaryButton(
                        text = "添加",
                        enabled = input.isNotBlank(),
                        onClick = {
                            onAdd(input)
                            input = ""
                        },
                    )
                }
                if (existingTags.isEmpty()) {
                    Text(
                        "还没有标签。标签用于跨文件夹整理；从笔记移除标签或删除标签都不会删除笔记。",
                        color = colors.textSecondary,
                    )
                } else {
                    existingTags.forEach { tag ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = TouchTarget.min),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text("#${tag.name}", modifier = Modifier.weight(1f), color = colors.textPrimary)
                            TextButton(
                                onClick = { onRemove(tag.id) },
                                modifier = Modifier.heightIn(min = TouchTarget.min),
                            ) { Text("移除", color = colors.textSecondary) }
                            TextButton(
                                onClick = { onDeleteTag(tag.id) },
                                modifier = Modifier.heightIn(min = TouchTarget.min),
                            ) { Text("删除标签", color = colors.warning) }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss, modifier = Modifier.heightIn(min = TouchTarget.min)) {
                Text("完成")
            }
        },
    )
}

@Composable
private fun FolderPickerDialog(
    folders: List<Folder>,
    selectedId: String?,
    onSelect: (Folder?) -> Unit,
    onDismiss: () -> Unit,
) {
    val colors = SuijianTheme.colors
    androidx.compose.material3.AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = colors.surfaceRaised,
        title = { Text("移动到文件夹") },
        text = {
            Column {
                FolderOption(
                    label = "无文件夹",
                    selected = selectedId == null,
                    onClick = { onSelect(null) },
                )
                folders.forEach { folder ->
                    FolderOption(
                        label = folder.name,
                        selected = selectedId == folder.id,
                        onClick = { onSelect(folder) },
                    )
                }
                if (folders.isEmpty()) {
                    Text(
                        "还没有文件夹。可在首页的「文件夹」中创建。",
                        style = MaterialTheme.typography.bodyMedium,
                        color = colors.textSecondary,
                        modifier = Modifier.padding(vertical = Spacing.md),
                    )
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss, modifier = Modifier.heightIn(min = TouchTarget.min)) {
                Text("取消")
            }
        },
    )
}

@Composable
private fun FolderOption(label: String, selected: Boolean, onClick: () -> Unit) {
    val colors = SuijianTheme.colors
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = TouchTarget.min)
            .clip(RoundedCornerShape(Radii.field))
            .clickable(onClick = onClick)
            .padding(horizontal = Spacing.sm),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            Icons.Outlined.Folder,
            contentDescription = null,
            tint = if (selected) colors.primary else colors.textSecondary,
            modifier = Modifier.size(18.dp),
        )
        Spacer(Modifier.width(Spacing.sm))
        Text(label, modifier = Modifier.weight(1f), color = colors.textPrimary)
        if (selected) {
            Icon(
                Icons.Filled.Check,
                contentDescription = "已选择",
                tint = colors.primary,
                modifier = Modifier.size(18.dp),
            )
        }
    }
}

@Composable
private fun AttachmentListDialog(
    attachments: List<Attachment>,
    onOpen: (Attachment) -> Unit,
    onRemove: (Attachment) -> Unit,
    onDismiss: () -> Unit,
) {
    val colors = SuijianTheme.colors
    androidx.compose.material3.AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = colors.surfaceRaised,
        title = { Text("图片附件（${attachments.size}）") },
        text = {
            Column {
                attachments.forEach { attachment ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = TouchTarget.min),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            "${attachment.mimeType.substringAfter('/')} · ${formatBytes(attachment.sizeBytes)}",
                            modifier = Modifier.weight(1f),
                            style = MaterialTheme.typography.bodyMedium,
                            color = colors.textPrimary,
                        )
                        TextButton(onClick = { onOpen(attachment) }) { Text("打开") }
                        TextButton(onClick = { onRemove(attachment) }) {
                            Text("移除", color = colors.warning)
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss, modifier = Modifier.heightIn(min = TouchTarget.min)) {
                Text("完成")
            }
        },
    )
}

private fun copyToClipboard(context: Context, title: String, body: String) {
    val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
    val text = if (title.isBlank()) body else "$title\n\n$body"
    clipboard.setPrimaryClip(ClipData.newPlainText("随笺笔记", text))
}

/** Routes a link click through [LinkPolicy]; never opens javascript: or other dangerous schemes. */
private fun handleLink(context: Context, raw: String, onMessage: (String) -> Unit) {
    when (val result = LinkPolicy.resolve(raw)) {
        is LinkPolicy.Result.Rejected -> onMessage(result.reason)
        is LinkPolicy.Result.InternalAttachment -> onMessage("图片引用请在附件区打开。")
        is LinkPolicy.Result.Open -> {
            val intent = Intent(Intent.ACTION_VIEW, Uri.parse(result.uri))
            val resolved = runCatching { context.startActivity(intent) }
            if (resolved.isFailure) {
                onMessage("无法打开此链接：设备上没有可处理它的应用。")
            }
        }
    }
}
