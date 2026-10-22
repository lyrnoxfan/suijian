package com.suijian.notes.ui.backup

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.outlined.FileDownload
import androidx.compose.material.icons.outlined.FileUpload
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.suijian.notes.data.backup.ImportMode
import com.suijian.notes.ui.components.ConfirmationDialog
import com.suijian.notes.ui.components.InlineNotice
import com.suijian.notes.ui.components.PrimaryButton
import com.suijian.notes.ui.components.SecondaryButton
import com.suijian.notes.ui.components.SectionLabel
import com.suijian.notes.ui.theme.Radii
import com.suijian.notes.ui.theme.Spacing
import com.suijian.notes.ui.theme.SuijianTheme
import com.suijian.notes.ui.theme.TouchTarget
import com.suijian.notes.util.TimeFormatter
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

@Composable
fun BackupScreen(
    viewModel: BackupViewModel,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val colors = SuijianTheme.colors
    val context = LocalContext.current
    var showImportConfirm by remember { mutableStateOf(false) }

    val exporter = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/zip"),
    ) { uri: Uri? ->
        if (uri != null) {
            // The stream is consumed and closed by BackupManager.exportTo inside a suspend call.
            @Suppress("Recycle")
            viewModel.export(uri) { chosen ->
                context.contentResolver.openOutputStream(chosen, "wt")
            }
        }
    }

    val importer = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument(),
    ) { uri: Uri? ->
        if (uri != null) {
            // The stream is consumed and closed by the import inspection step.
            @Suppress("Recycle")
            viewModel.inspect {
                context.contentResolver.openInputStream(uri)
            }
        }
    }

    Scaffold(
        modifier = modifier,
        containerColor = colors.background,
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        "备份与恢复",
                        style = MaterialTheme.typography.titleLarge,
                        modifier = Modifier.semantics { heading() },
                    )
                },
                navigationIcon = {
                    IconButton(onClick = onBack, modifier = Modifier.size(TouchTarget.min)) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "返回")
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = colors.background),
                windowInsets = WindowInsets.statusBars,
            )
        },
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .navigationBarsPadding(),
        ) {
            InlineNotice(
                text = "备份由你主动创建并保存到你选择的位置，不会自动上传。笔记本身未加密，请妥善保管备份文件。",
                modifier = Modifier.padding(horizontal = Spacing.lg, vertical = Spacing.sm),
            )

            when (val phase = state.phase) {
                BackupPhase.Idle -> IdleContent(
                    onExport = {
                        exporter.launch("suijian-backup-${TimeFormatter.fileStamp()}.zip")
                    },
                    onImport = { importer.launch(arrayOf("application/zip", "application/octet-stream")) },
                )

                BackupPhase.Exporting -> BusyContent("正在创建备份…", "正在打包笔记、文件夹、标签与图片附件。")
                BackupPhase.Inspecting -> BusyContent("正在检查备份…", "验证格式、校验和与附件，确认不会损坏现有数据。")
                BackupPhase.Importing -> BusyContent("正在导入…", "所有内容会在一个数据库事务中写入；失败时不会留下部分导入。")

                is BackupPhase.ExportDone -> ResultCard(
                    title = "备份已创建",
                    message = "备份已写入你选择的位置。请确认文件可见，并在需要时复制到其他设备或存储位置。",
                    onDone = viewModel::reset,
                    onAgain = {
                        viewModel.reset()
                        exporter.launch("suijian-backup-${TimeFormatter.fileStamp()}.zip")
                    },
                    againLabel = "再导出一份",
                )

                is BackupPhase.Failed -> FailureCard(
                    message = phase.message,
                    duringImport = phase.duringImport,
                    onRetry = {
                        viewModel.reset()
                        if (phase.duringImport) {
                            importer.launch(arrayOf("application/zip", "application/octet-stream"))
                        } else {
                            exporter.launch("suijian-backup-${TimeFormatter.fileStamp()}.zip")
                        }
                    },
                    onDismiss = viewModel::reset,
                )

                is BackupPhase.ReadyToImport -> ImportPreviewContent(
                    phase = phase,
                    onModeChange = viewModel::setMode,
                    onConfirm = { showImportConfirm = true },
                    onCancel = viewModel::reset,
                )

                is BackupPhase.ImportDone -> ImportSummaryContent(
                    summary = phase.summary,
                    onDone = viewModel::reset,
                )
            }
            Spacer(Modifier.padding(bottom = Spacing.xxl))
        }
    }

    if (showImportConfirm) {
        val phase = state.phase as? BackupPhase.ReadyToImport
        if (phase != null) {
            ConfirmationDialog(
                title = "开始导入？",
                message = buildString {
                    append("将导入 ${phase.preview.noteCount} 篇笔记、${phase.preview.folderCount} 个文件夹、")
                    append("${phase.preview.tagCount} 个标签和 ${phase.preview.attachmentCount} 个附件。")
                    append(
                        if (phase.mode == ImportMode.SKIP_DUPLICATES) {
                            "ID 相同的现有笔记会被跳过，现有数据不会被覆盖。"
                        } else {
                            "重复笔记会以新 ID 作为副本导入，现有数据不会被覆盖。"
                        },
                    )
                },
                confirmLabel = "开始导入",
                onConfirm = {
                    showImportConfirm = false
                    viewModel.confirmImport()
                },
                onDismiss = { showImportConfirm = false },
            )
        }
    }
}

@Composable
private fun IdleContent(onExport: () -> Unit, onImport: () -> Unit) {
    val colors = SuijianTheme.colors
    SectionLabel("导出")
    ActionCard(
        icon = Icons.Outlined.FileDownload,
        title = "创建整库备份（ZIP）",
        description = "包含所有笔记（含回收站）、文件夹、标签和图片附件，带版本号与 SHA-256 校验。",
        actionLabel = "选择保存位置",
        onAction = onExport,
    )
    SectionLabel("导入")
    ActionCard(
        icon = Icons.Outlined.FileUpload,
        title = "从备份恢复",
        description = "导入前会先完整检查文件并显示数量预览。默认合并，不覆盖现有笔记。",
        actionLabel = "选择备份文件",
        onAction = onImport,
    )
    Spacer(Modifier.size(Spacing.md))
    InlineNotice(
        text = "应用不会自动清空回收站，也不会因导入而删除现有笔记。只有你明确确认的导入才会写入数据。",
        modifier = Modifier.padding(horizontal = Spacing.lg),
    )
    Spacer(Modifier.size(Spacing.sm))
    Text(
        "备份不包含任何账户、遥测或网络标识。",
        modifier = Modifier.padding(horizontal = Spacing.lg),
        style = MaterialTheme.typography.bodySmall,
        color = colors.textTertiary,
    )
}

@Composable
private fun ActionCard(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    title: String,
    description: String,
    actionLabel: String,
    onAction: () -> Unit,
) {
    val colors = SuijianTheme.colors
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = Spacing.lg, vertical = Spacing.xs),
        shape = RoundedCornerShape(Radii.card),
        color = colors.surface,
    ) {
        Column(Modifier.padding(Spacing.lg)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(icon, contentDescription = null, tint = colors.accent, modifier = Modifier.size(22.dp))
                Spacer(Modifier.width(Spacing.sm))
                Text(title, style = MaterialTheme.typography.titleMedium, color = colors.textPrimary)
            }
            Spacer(Modifier.size(Spacing.xs))
            Text(description, style = MaterialTheme.typography.bodyMedium, color = colors.textSecondary)
            Spacer(Modifier.size(Spacing.md))
            SecondaryButton(text = actionLabel, onClick = onAction)
        }
    }
}

@Composable
private fun BusyContent(title: String, description: String) {
    val colors = SuijianTheme.colors
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(Spacing.xxxl),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        CircularProgressIndicator(color = colors.accent, strokeWidth = 2.dp)
        Spacer(Modifier.size(Spacing.lg))
        Text(title, style = MaterialTheme.typography.titleMedium, color = colors.textPrimary)
        Spacer(Modifier.size(Spacing.xs))
        Text(description, style = MaterialTheme.typography.bodyMedium, color = colors.textSecondary)
    }
}

@Composable
private fun ResultCard(
    title: String,
    message: String,
    onDone: () -> Unit,
    onAgain: (() -> Unit)? = null,
    againLabel: String? = null,
) {
    val colors = SuijianTheme.colors
    Column(Modifier.padding(Spacing.lg)) {
        InlineNotice(text = message)
        Spacer(Modifier.size(Spacing.md))
        Row(horizontalArrangement = Arrangement.spacedBy(Spacing.sm)) {
            PrimaryButton("完成", onClick = onDone)
            if (onAgain != null && againLabel != null) {
                SecondaryButton(againLabel, onClick = onAgain)
            }
        }
    }
}

@Composable
private fun FailureCard(
    message: String,
    duringImport: Boolean,
    onRetry: () -> Unit,
    onDismiss: () -> Unit,
) {
    Column(Modifier.padding(Spacing.lg)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(
                Icons.Outlined.ErrorOutline,
                contentDescription = "错误",
                tint = SuijianTheme.colors.warning,
                modifier = Modifier.size(22.dp),
            )
            Spacer(Modifier.width(Spacing.sm))
            Text(
                if (duringImport) "导入未完成" else "导出未完成",
                style = MaterialTheme.typography.titleMedium,
                color = SuijianTheme.colors.textPrimary,
            )
        }
        Spacer(Modifier.size(Spacing.sm))
        InlineNotice(
            text = if (duringImport) "$message\n本地数据库保持原样，没有部分导入。" else message,
            warning = true,
        )
        Spacer(Modifier.size(Spacing.md))
        Row(horizontalArrangement = Arrangement.spacedBy(Spacing.sm)) {
            PrimaryButton("重试", onClick = onRetry)
            SecondaryButton("返回", onClick = onDismiss)
        }
    }
}

@Composable
private fun ImportPreviewContent(
    phase: BackupPhase.ReadyToImport,
    onModeChange: (ImportMode) -> Unit,
    onConfirm: () -> Unit,
    onCancel: () -> Unit,
) {
    val colors = SuijianTheme.colors
    val preview = phase.preview
    SectionLabel("导入预览")
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = Spacing.lg),
        shape = RoundedCornerShape(Radii.card),
        color = colors.surface,
    ) {
        Column(Modifier.padding(Spacing.lg), verticalArrangement = Arrangement.spacedBy(Spacing.sm)) {
            Text("备份信息", style = MaterialTheme.typography.titleMedium, color = colors.textPrimary)
            InfoLine("导出时间", formatExportTime(preview.exportedAtEpochMillis))
            InfoLine("格式版本", "v${preview.formatVersion}")
            if (preview.appVersion.isNotBlank()) InfoLine("导出应用版本", preview.appVersion)
            InfoLine("笔记", "${preview.noteCount} 篇")
            InfoLine("文件夹", "${preview.folderCount} 个")
            InfoLine("标签", "${preview.tagCount} 个")
            InfoLine("图片附件", "${preview.attachmentCount} 个")
            InfoLine("文件解压后大小", com.suijian.notes.ui.components.formatBytes(preview.totalBytes))
            if (preview.duplicateNoteCount > 0 || preview.duplicateFolderCount > 0 || preview.duplicateTagCount > 0) {
                Spacer(Modifier.size(Spacing.xs))
                InlineNotice(
                    text = "检测到重复：${preview.duplicateNoteCount} 篇笔记、${preview.duplicateFolderCount} 个文件夹、${preview.duplicateTagCount} 个标签与本地 ID 相同。现有记录不会被覆盖。",
                    warning = true,
                )
            }
        }
    }

    SectionLabel("重复项处理")
    Column(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = Spacing.lg),
        verticalArrangement = Arrangement.spacedBy(Spacing.sm),
    ) {
        ImportModeOption(
            selected = phase.mode == ImportMode.SKIP_DUPLICATES,
            title = "合并（跳过重复）— 推荐",
            description = "保留现有笔记，跳过 ID 相同的记录。文件夹和标签按 ID 或名称合并。",
            onClick = { onModeChange(ImportMode.SKIP_DUPLICATES) },
        )
        ImportModeOption(
            selected = phase.mode == ImportMode.IMPORT_AS_COPY,
            title = "作为副本导入",
            description = "为重复笔记生成新 ID 并全部导入，现有笔记保持不变。",
            onClick = { onModeChange(ImportMode.IMPORT_AS_COPY) },
        )
    }

    Spacer(Modifier.size(Spacing.lg))
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = Spacing.lg),
        horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
    ) {
        PrimaryButton("导入", onClick = onConfirm, modifier = Modifier.weight(1f))
        SecondaryButton("取消", onClick = onCancel, modifier = Modifier.weight(1f))
    }
}

@Composable
private fun ImportModeOption(selected: Boolean, title: String, description: String, onClick: () -> Unit) {
    val colors = SuijianTheme.colors
    Surface(
        shape = RoundedCornerShape(Radii.card),
        color = if (selected) colors.primaryContainer else colors.surface,
        border = androidx.compose.foundation.BorderStroke(1.dp, if (selected) colors.primary else colors.border),
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(Radii.card))
            .clickable(role = Role.RadioButton, onClick = onClick),
    ) {
        Row(Modifier.padding(Spacing.md), verticalAlignment = Alignment.Top) {
            Box(
                modifier = Modifier
                    .padding(top = 2.dp)
                    .size(18.dp)
                    .clip(RoundedCornerShape(9.dp))
                    .background(if (selected) colors.primary else androidx.compose.ui.graphics.Color.Transparent)
                    .then(
                        if (!selected) {
                            Modifier.background(colors.surface)
                        } else Modifier,
                    ),
                contentAlignment = Alignment.Center,
            ) {
                if (selected) {
                    Icon(Icons.Filled.Check, contentDescription = "已选择", tint = colors.onPrimary, modifier = Modifier.size(12.dp))
                }
            }
            Spacer(Modifier.width(Spacing.md))
            Column {
                Text(
                    title,
                    style = MaterialTheme.typography.bodyLarge,
                    fontWeight = FontWeight.Medium,
                    color = if (selected) colors.onPrimaryContainer else colors.textPrimary,
                )
                Text(
                    description,
                    style = MaterialTheme.typography.bodySmall,
                    color = if (selected) colors.onPrimaryContainer else colors.textSecondary,
                )
            }
        }
    }
}

@Composable
private fun ImportSummaryContent(
    summary: com.suijian.notes.data.backup.ImportSummary,
    onDone: () -> Unit,
) {
    val colors = SuijianTheme.colors
    SectionLabel("导入完成")
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = Spacing.lg),
        shape = RoundedCornerShape(Radii.card),
        color = colors.surface,
    ) {
        Column(Modifier.padding(Spacing.lg), verticalArrangement = Arrangement.spacedBy(Spacing.sm)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Filled.Check, contentDescription = null, tint = colors.success, modifier = Modifier.size(22.dp))
                Spacer(Modifier.width(Spacing.sm))
                Text("导入已完成", style = MaterialTheme.typography.titleMedium, color = colors.textPrimary)
            }
            InfoLine("新增笔记", "${summary.addedNotes} 篇")
            InfoLine("作为副本导入", "${summary.copiedNotes} 篇")
            InfoLine("跳过重复", "${summary.skippedNotes} 篇")
            InfoLine("新增文件夹", "${summary.addedFolders} 个")
            InfoLine("新增标签", "${summary.addedTags} 个")
            InfoLine("导入附件", "${summary.addedAttachments} 个")
            InfoLine("失败", "${summary.failed} 项")
        }
    }
    Spacer(Modifier.size(Spacing.lg))
    Box(Modifier.padding(horizontal = Spacing.lg)) {
        PrimaryButton("完成", onClick = onDone)
    }
}

@Composable
private fun InfoLine(label: String, value: String) {
    val colors = SuijianTheme.colors
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 28.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label, modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium, color = colors.textSecondary)
        Text(value, style = MaterialTheme.typography.bodyMedium, color = colors.textPrimary, fontWeight = FontWeight.Medium)
    }
}

private fun formatExportTime(epochMillis: Long): String {
    if (epochMillis <= 0) return "未知"
    return runCatching {
        DateTimeFormatter.ofLocalizedDateTime(FormatStyle.MEDIUM, FormatStyle.SHORT)
            .withZone(ZoneId.systemDefault())
            .withLocale(java.util.Locale.getDefault())
            .format(Instant.ofEpochMilli(epochMillis))
    }.getOrDefault(TimeFormatter.full(epochMillis))
}
