package com.suijian.notes.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PushPin
import androidx.compose.material.icons.outlined.Archive
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.suijian.notes.domain.Note
import com.suijian.notes.domain.Tag
import com.suijian.notes.domain.displayTitle
import com.suijian.notes.domain.markdown.MarkdownParser
import com.suijian.notes.ui.theme.Elevation
import com.suijian.notes.ui.theme.Radii
import com.suijian.notes.ui.theme.Spacing
import com.suijian.notes.ui.theme.SuijianTheme
import com.suijian.notes.util.TimeFormatter

/**
 * One row in the notes list. Pinned state is shown with both an icon and text so colour is never
 * the only cue. Long-press opens the same actions as the overflow button.
 */
@Composable
fun NoteRow(
    note: Note,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    tags: List<Tag> = emptyList(),
    trailing: (@Composable () -> Unit)? = null,
    showFolder: Boolean = true,
) {
    val colors = SuijianTheme.colors
    val preview = MarkdownParser.toPlainText(note.body, maxLength = 140)
    Surface(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = Spacing.lg, vertical = Spacing.xs)
            .semantics(mergeDescendants = true) {
                if (note.pinned) stateDescription = "已置顶"
            },
        shape = RoundedCornerShape(Radii.card),
        color = colors.surface,
        shadowElevation = Elevation.card,
    ) {
        Row(
            modifier = Modifier
                .combinedClickable(onClick = onClick)
                .padding(horizontal = Spacing.lg, vertical = Spacing.md),
            verticalAlignment = Alignment.Top,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (note.pinned) {
                        Icon(
                            Icons.Filled.PushPin,
                            contentDescription = null,
                            tint = colors.accent,
                            modifier = Modifier.size(14.dp),
                        )
                        Spacer(Modifier.width(Spacing.xs))
                    }
                    Text(
                        text = note.displayTitle,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = colors.textPrimary,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                if (preview.isNotBlank()) {
                    Spacer(Modifier.size(Spacing.xs))
                    Text(
                        text = preview,
                        style = MaterialTheme.typography.bodyMedium,
                        color = colors.textSecondary,
                        maxLines = 3,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Spacer(Modifier.size(Spacing.sm))
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
                ) {
                    Text(
                        text = TimeFormatter.listLabel(note.updatedAt),
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.textTertiary,
                    )
                    if (note.pinned) {
                        StatusPill(
                            text = "置顶",
                            icon = Icons.Filled.PushPin,
                            contentColor = colors.onPrimaryContainer,
                            containerColor = colors.primaryContainer,
                            contentDescription = "置顶笔记",
                        )
                    }
                    if (note.archived && note.deletedAt == null) {
                        StatusPill(
                            text = "已归档",
                            icon = Icons.Outlined.Archive,
                            contentColor = colors.textSecondary,
                            containerColor = colors.surfaceMuted,
                            contentDescription = "已归档笔记",
                        )
                    }
                    if (note.deletedAt != null) {
                        StatusPill(
                            text = "回收站",
                            icon = Icons.Outlined.DeleteOutline,
                            contentColor = colors.onWarningContainer,
                            containerColor = colors.warningContainer,
                            contentDescription = "在回收站中",
                        )
                    }
                    if (showFolder && note.folderName != null) {
                        Text(
                            text = note.folderName,
                            style = MaterialTheme.typography.bodySmall,
                            color = colors.textTertiary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                if (tags.isNotEmpty()) {
                    Spacer(Modifier.size(Spacing.sm))
                    Row(horizontalArrangement = Arrangement.spacedBy(Spacing.xs)) {
                        tags.take(3).forEach { tag ->
                            Surface(
                                shape = RoundedCornerShape(Radii.pill),
                                color = colors.surfaceMuted,
                            ) {
                                Text(
                                    text = "#${tag.name}",
                                    modifier = Modifier.padding(horizontal = Spacing.sm, vertical = 2.dp),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = colors.textSecondary,
                                    maxLines = 1,
                                )
                            }
                        }
                        if (tags.size > 3) {
                            Text(
                                "+${tags.size - 3}",
                                style = MaterialTheme.typography.bodySmall,
                                color = colors.textTertiary,
                                modifier = Modifier.padding(top = 2.dp),
                            )
                        }
                    }
                }
            }
            if (trailing != null) {
                Spacer(Modifier.width(Spacing.sm))
                trailing()
            }
        }
    }
}

/** Filter chip: pill-shaped by design. Selected state adds a check icon, not just colour. */
@Composable
fun FilterChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    leading: androidx.compose.ui.graphics.vector.ImageVector? = null,
) {
    val colors = SuijianTheme.colors
    Surface(
        modifier = modifier
            .heightIn(min = 40.dp)
            .clip(RoundedCornerShape(Radii.pill))
            .border(
                width = 1.dp,
                color = if (selected) colors.primary else colors.border,
                shape = RoundedCornerShape(Radii.pill),
            )
            .clickable(role = Role.Tab, onClick = onClick),
        shape = RoundedCornerShape(Radii.pill),
        color = if (selected) colors.primaryContainer else colors.surface,
    ) {
        Row(
            modifier = Modifier.padding(horizontal = Spacing.md, vertical = Spacing.sm),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(Spacing.xs),
        ) {
            if (leading != null) {
                Icon(
                    leading,
                    contentDescription = null,
                    tint = if (selected) colors.onPrimaryContainer else colors.textSecondary,
                    modifier = Modifier.size(15.dp),
                )
            }
            Text(
                text = label,
                style = MaterialTheme.typography.labelLarge,
                color = if (selected) colors.onPrimaryContainer else colors.textSecondary,
                fontWeight = if (selected) FontWeight.Medium else FontWeight.Normal,
            )
        }
    }
}

/** Adds talkback custom actions for common row operations. */
fun Modifier.noteActions(
    pinned: Boolean,
    inTrash: Boolean,
    onPin: (() -> Unit)?,
    onArchive: (() -> Unit)?,
    onDelete: (() -> Unit)?,
    onRestore: (() -> Unit)?,
): Modifier = this.semantics {
    val actions = mutableListOf<CustomAccessibilityAction>()
    if (onPin != null) {
        actions += CustomAccessibilityAction(if (pinned) "取消置顶" else "置顶") {
            onPin(); true
        }
    }
    if (onArchive != null && !inTrash) {
        actions += CustomAccessibilityAction("归档") { onArchive(); true }
    }
    if (onDelete != null) {
        actions += CustomAccessibilityAction(if (inTrash) "永久删除" else "移到回收站") { onDelete(); true }
    }
    if (onRestore != null && inTrash) {
        actions += CustomAccessibilityAction("恢复") { onRestore(); true }
    }
    customActions = actions
}

@Composable
fun DividerLine(modifier: Modifier = Modifier) {
    androidx.compose.material3.HorizontalDivider(
        modifier = modifier.padding(horizontal = Spacing.lg),
        thickness = 0.5.dp,
        color = SuijianTheme.colors.border,
    )
}
