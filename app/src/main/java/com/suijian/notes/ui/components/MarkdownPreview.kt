package com.suijian.notes.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material.icons.outlined.Link
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.suijian.notes.domain.markdown.InlineParser
import com.suijian.notes.domain.markdown.MarkdownParser
import com.suijian.notes.ui.theme.Radii
import com.suijian.notes.ui.theme.Spacing
import com.suijian.notes.ui.theme.SuijianTheme

/**
 * Native Compose Markdown preview — no WebView, no HTML execution.
 * Clicking a link routes through [onOpenLink], which applies [LinkPolicy] in the caller.
 */
@Composable
fun MarkdownPreview(
    markdown: String,
    modifier: Modifier = Modifier,
    baseFontSizeSp: Float = 16f,
    onOpenLink: ((String) -> Unit)? = null,
    onImageClick: ((String) -> Unit)? = null,
) {
    val colors = SuijianTheme.colors
    val blocks = MarkdownParser.parse(markdown)
    if (blocks.isEmpty()) {
        Text(
            text = "预览将在这里显示。输入 Markdown 正文即可查看格式效果。",
            color = colors.textTertiary,
            style = MaterialTheme.typography.bodyMedium,
            modifier = modifier.padding(vertical = Spacing.sm),
        )
        return
    }
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(Spacing.sm)) {
        blocks.forEach { block ->
            when (block) {
                is MarkdownParser.Block.Heading -> {
                    val size = when (block.level) {
                        1 -> baseFontSizeSp + 10f
                        2 -> baseFontSizeSp + 6f
                        3 -> baseFontSizeSp + 3f
                        else -> baseFontSizeSp + 1f
                    }
                    InlineText(
                        runs = InlineParser.parse(block.raw),
                        style = TextStyle(
                            fontSize = size.sp,
                            fontWeight = FontWeight.SemiBold,
                            lineHeight = (size + 8).sp,
                        ),
                        onOpenLink = onOpenLink,
                    )
                }

                is MarkdownParser.Block.Paragraph -> InlineText(
                    runs = InlineParser.parse(block.raw),
                    style = TextStyle(fontSize = baseFontSizeSp.sp, lineHeight = (baseFontSizeSp + 9).sp),
                    onOpenLink = onOpenLink,
                )

                is MarkdownParser.Block.Quote -> Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(Radii.field))
                        .background(colors.surfaceMuted)
                        .padding(Spacing.md),
                ) {
                    Box(
                        Modifier
                            .width(3.dp)
                            .height(24.dp)
                            .clip(RoundedCornerShape(2.dp))
                            .background(colors.accent),
                    )
                    Spacer(Modifier.width(Spacing.md))
                    InlineText(
                        runs = InlineParser.parse(block.raw),
                        style = TextStyle(
                            fontSize = baseFontSizeSp.sp,
                            lineHeight = (baseFontSizeSp + 9).sp,
                            color = colors.textSecondary,
                        ),
                        onOpenLink = onOpenLink,
                    )
                }

                is MarkdownParser.Block.CodeBlock -> Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(Radii.field))
                        .background(colors.surfaceMuted)
                        .border(1.dp, colors.border, RoundedCornerShape(Radii.field))
                        .padding(Spacing.md),
                ) {
                    if (!block.language.isNullOrBlank()) {
                        Text(
                            block.language,
                            style = MaterialTheme.typography.bodySmall,
                            color = colors.textTertiary,
                        )
                        Spacer(Modifier.size(Spacing.xs))
                    }
                    SelectionContainer {
                        Text(
                            text = block.code,
                            fontFamily = FontFamily.Monospace,
                            fontSize = (baseFontSizeSp - 1f).sp,
                            lineHeight = (baseFontSizeSp + 7).sp,
                            color = colors.textPrimary,
                            softWrap = true,
                        )
                    }
                }

                is MarkdownParser.Block.BulletList -> Column(verticalArrangement = Arrangement.spacedBy(Spacing.xs)) {
                    block.items.forEach { item ->
                        Row(
                            modifier = Modifier.padding(start = (item.indent * 16).dp),
                            verticalAlignment = Alignment.Top,
                        ) {
                            if (item.checked != null) {
                                TaskBox(checked = item.checked)
                            } else {
                                Text("•", color = colors.textSecondary, fontSize = baseFontSizeSp.sp)
                            }
                            Spacer(Modifier.width(Spacing.sm))
                            Box(Modifier.weight(1f)) {
                                InlineText(
                                    runs = InlineParser.parse(item.raw),
                                    style = TextStyle(
                                        fontSize = baseFontSizeSp.sp,
                                        lineHeight = (baseFontSizeSp + 8).sp,
                                        textDecoration = if (item.checked == true) TextDecoration.LineThrough else null,
                                        color = if (item.checked == true) colors.textTertiary else colors.textPrimary,
                                    ),
                                    onOpenLink = onOpenLink,
                                )
                            }
                        }
                    }
                }

                is MarkdownParser.Block.OrderedList -> Column(verticalArrangement = Arrangement.spacedBy(Spacing.xs)) {
                    block.items.forEachIndexed { index, item ->
                        Row(
                            modifier = Modifier.padding(start = (item.indent * 16).dp),
                            verticalAlignment = Alignment.Top,
                        ) {
                            Text(
                                "${block.start + index}.",
                                color = colors.textSecondary,
                                fontSize = baseFontSizeSp.sp,
                            )
                            Spacer(Modifier.width(Spacing.sm))
                            Box(Modifier.weight(1f)) {
                                InlineText(
                                    runs = InlineParser.parse(item.raw),
                                    style = TextStyle(fontSize = baseFontSizeSp.sp, lineHeight = (baseFontSizeSp + 8).sp),
                                    onOpenLink = onOpenLink,
                                )
                            }
                        }
                    }
                }

                MarkdownParser.Block.Divider -> Box(
                    Modifier
                        .fillMaxWidth()
                        .padding(vertical = Spacing.sm)
                        .height(1.dp)
                        .background(colors.border),
                )

                is MarkdownParser.Block.Image -> Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(Radii.field))
                        .background(colors.primaryContainer)
                        .clickable(
                            enabled = onImageClick != null && block.target.startsWith("attachment:"),
                            role = Role.Button,
                            onClick = { onImageClick?.invoke(block.target.removePrefix("attachment:")) },
                        )
                        .padding(Spacing.md),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
                ) {
                    Icon(
                        Icons.Outlined.Image,
                        contentDescription = null,
                        tint = colors.onPrimaryContainer,
                        modifier = Modifier.size(20.dp),
                    )
                    Text(
                        text = block.alt.ifBlank { "图片附件" },
                        color = colors.onPrimaryContainer,
                        style = MaterialTheme.typography.bodyMedium,
                    )
                }
            }
        }
    }
}

@Composable
private fun TaskBox(checked: Boolean) {
    val colors = SuijianTheme.colors
    Box(
        modifier = Modifier
            .padding(top = 3.dp)
            .size(16.dp)
            .clip(RoundedCornerShape(4.dp))
            .background(if (checked) colors.primary else Color.Transparent)
            .border(1.5.dp, if (checked) colors.primary else colors.borderStrong, RoundedCornerShape(4.dp))
            .semantics { contentDescription = if (checked) "已完成任务" else "未完成任务" },
        contentAlignment = Alignment.Center,
    ) {
        if (checked) {
            Icon(
                Icons.Filled.Check,
                contentDescription = null,
                tint = colors.onPrimary,
                modifier = Modifier.size(11.dp),
            )
        }
    }
}

@Composable
private fun InlineText(
    runs: List<InlineParser.Run>,
    style: TextStyle,
    onOpenLink: ((String) -> Unit)?,
) {
    val colors = SuijianTheme.colors
    if (runs.isEmpty()) return
    SelectionContainer {
        androidx.compose.foundation.text.BasicText(
            text = buildInlineAnnotated(runs, colors.textPrimary, colors.primary, colors.surfaceMuted),
            style = style,
            modifier = Modifier.fillMaxWidth(),
        )
    }
    // Links are exposed as explicit, accessible buttons below the text so they can be activated
    // reliably with TalkBack and never rely on tapping coloured text alone. Unsafe schemes remain
    // visible here so the caller can explain why they are refused instead of silently dropping them.
    val links = runs.mapNotNull { it.link }.distinct()
    if (links.isNotEmpty() && onOpenLink != null) {
        Column(verticalArrangement = Arrangement.spacedBy(Spacing.xxs)) {
            links.forEach { link ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(Radii.field))
                        .clickable(role = Role.Button) { onOpenLink(link) }
                        .heightIn(min = 48.dp)
                        .padding(horizontal = Spacing.sm, vertical = Spacing.xs),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(Spacing.xs),
                ) {
                    Icon(
                        Icons.Outlined.Link,
                        contentDescription = null,
                        tint = colors.primary,
                        modifier = Modifier.size(14.dp),
                    )
                    Text(
                        text = link,
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.primary,
                        maxLines = 1,
                    )
                }
            }
        }
    }
}

private fun buildInlineAnnotated(
    runs: List<InlineParser.Run>,
    textColor: Color,
    linkColor: Color,
    codeBackground: Color,
): AnnotatedString = buildAnnotatedString {
    runs.forEach { run ->
        withStyle(
            SpanStyle(
                color = if (run.link != null) linkColor else textColor,
                fontWeight = if (run.bold) FontWeight.SemiBold else null,
                fontStyle = if (run.italic) FontStyle.Italic else null,
                textDecoration = when {
                    run.strikethrough && run.link != null -> TextDecoration.combine(
                        listOf(TextDecoration.LineThrough, TextDecoration.Underline),
                    )
                    run.strikethrough -> TextDecoration.LineThrough
                    run.link != null -> TextDecoration.Underline
                    else -> null
                },
                fontFamily = if (run.code) FontFamily.Monospace else null,
                background = if (run.code) codeBackground else Color.Unspecified,
            ),
        ) {
            append(run.text)
        }
    }
}

@Composable
fun AttachmentStrip(
    attachments: List<com.suijian.notes.domain.Attachment>,
    onOpen: (com.suijian.notes.domain.Attachment) -> Unit,
    modifier: Modifier = Modifier,
    onRemove: ((com.suijian.notes.domain.Attachment) -> Unit)? = null,
) {
    if (attachments.isEmpty()) return
    val colors = SuijianTheme.colors
    Row(
        modifier = modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
    ) {
        attachments.forEach { attachment ->
            Column(
                modifier = Modifier
                    .clip(RoundedCornerShape(Radii.field))
                    .background(colors.surfaceMuted)
                    .clickable(role = Role.Button) { onOpen(attachment) }
                    .padding(Spacing.sm),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Icon(
                    Icons.Outlined.Image,
                    contentDescription = null,
                    tint = colors.textSecondary,
                    modifier = Modifier.size(22.dp),
                )
                Spacer(Modifier.size(Spacing.xs))
                Text(
                    text = formatBytes(attachment.sizeBytes),
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.textSecondary,
                )
                if (onRemove != null) {
                    Text(
                        "移除",
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.warning,
                        modifier = Modifier
                            .clickable(role = Role.Button) { onRemove(attachment) }
                            .heightIn(min = 48.dp)
                            .padding(horizontal = Spacing.sm),
                    )
                }
            }
        }
    }
}

fun formatBytes(bytes: Long): String = when {
    bytes < 1024 -> "$bytes B"
    bytes < 1024 * 1024 -> "%.1f KB".format(bytes / 1024.0)
    else -> "%.1f MB".format(bytes / (1024.0 * 1024.0))
}
