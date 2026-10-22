package com.suijian.notes.ui.share

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.suijian.notes.ui.components.EmptyState
import com.suijian.notes.ui.components.InlineNotice
import com.suijian.notes.ui.components.PrimaryButton
import com.suijian.notes.ui.components.SecondaryButton
import com.suijian.notes.ui.theme.Radii
import com.suijian.notes.ui.theme.Spacing
import com.suijian.notes.ui.theme.SuijianTheme

/**
 * Confirmation screen for content shared into the app. Nothing is written until the user taps
 * save; text is shown in full and images are explicitly described before import.
 */
@Composable
fun ShareIntakeScreen(
    viewModel: ShareIntakeViewModel,
    onOpenNote: (String) -> Unit,
    onCancel: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val colors = SuijianTheme.colors

    LaunchedEffect(state.createdNoteId) {
        state.createdNoteId?.let { onOpenNote(it) }
    }

    Scaffold(
        modifier = modifier,
        containerColor = colors.background,
        topBar = {
            TopAppBar(
                title = { Text("保存分享的内容") },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = colors.background),
            )
        },
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .imePadding()
                .navigationBarsPadding()
                .padding(Spacing.lg),
            verticalArrangement = Arrangement.spacedBy(Spacing.md),
        ) {
            state.error?.let { InlineNotice(text = it, warning = true) }

            when (val payload = state.payload) {
                SharePayload.None -> EmptyState(
                    title = "没有收到分享内容",
                    description = "请从其他应用重新分享文字或图片到随笺。",
                    icon = Icons.Outlined.Share,
                )

                is SharePayload.Unsupported -> EmptyState(
                    title = "无法导入这次分享",
                    description = payload.reason,
                    icon = Icons.Outlined.Share,
                )

                is SharePayload.Text -> {
                    Text("文本内容", style = MaterialTheme.typography.titleMedium, color = colors.textPrimary)
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(Radii.card),
                        color = colors.surface,
                    ) {
                        Text(
                            text = payload.text,
                            modifier = Modifier.padding(Spacing.md),
                            style = MaterialTheme.typography.bodyMedium,
                            color = colors.textPrimary,
                        )
                    }
                    Text(
                        "将新建一篇笔记，正文保存为上面的文字。你可以在编辑器中继续修改。",
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.textSecondary,
                    )
                }

                is SharePayload.Image -> {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            Icons.Outlined.Image,
                            contentDescription = null,
                            tint = colors.accent,
                            modifier = Modifier.size(22.dp),
                        )
                        Spacer(Modifier.width(Spacing.sm))
                        Text("图片附件", style = MaterialTheme.typography.titleMedium, color = colors.textPrimary)
                    }
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(Radii.card),
                        color = colors.surface,
                    ) {
                        Column(Modifier.padding(Spacing.md)) {
                            Text(
                                text = payload.label ?: "来自分享的图片",
                                style = MaterialTheme.typography.bodyLarge,
                                fontWeight = FontWeight.Medium,
                                color = colors.textPrimary,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Spacer(Modifier.size(Spacing.xs))
                            Text(
                                "类型：${payload.mimeType ?: "未知"}",
                                style = MaterialTheme.typography.bodySmall,
                                color = colors.textSecondary,
                            )
                        }
                    }
                    InlineNotice(
                        text = "确认后会新建一篇笔记，并把这张图片复制到应用的私有存储。原图不会从来源应用中删除。",
                    )
                }
            }

            Spacer(Modifier.size(Spacing.sm))
            when (state.payload) {
                is SharePayload.Text -> Row(horizontalArrangement = Arrangement.spacedBy(Spacing.sm)) {
                    PrimaryButton(
                        text = if (state.busy) "正在保存…" else "保存为新笔记",
                        enabled = !state.busy,
                        onClick = viewModel::saveText,
                    )
                    SecondaryButton("取消", onClick = onCancel)
                }

                is SharePayload.Image -> Row(horizontalArrangement = Arrangement.spacedBy(Spacing.sm)) {
                    PrimaryButton(
                        text = if (state.busy) "正在保存…" else "保存图片并新建笔记",
                        enabled = !state.busy,
                        onClick = viewModel::saveImage,
                    )
                    SecondaryButton("取消", onClick = onCancel)
                }

                else -> SecondaryButton("返回", onClick = onCancel)
            }
            if (state.busy) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(14.dp),
                        strokeWidth = 1.5.dp,
                        color = colors.accent,
                    )
                    Spacer(Modifier.width(Spacing.sm))
                    Text("正在写入本地存储…", style = MaterialTheme.typography.bodySmall, color = colors.textSecondary)
                }
            }
        }
    }
}
