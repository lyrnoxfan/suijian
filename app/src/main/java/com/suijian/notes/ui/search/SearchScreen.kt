package com.suijian.notes.ui.search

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
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.Label
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.SearchOff
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.suijian.notes.domain.Note
import com.suijian.notes.domain.displayTitle
import com.suijian.notes.domain.markdown.MarkdownParser
import com.suijian.notes.ui.components.EmptyState
import com.suijian.notes.ui.components.InlineNotice
import com.suijian.notes.ui.theme.Radii
import com.suijian.notes.ui.theme.Spacing
import com.suijian.notes.ui.theme.SuijianTheme
import com.suijian.notes.ui.theme.TouchTarget
import com.suijian.notes.util.TimeFormatter

/**
 * Search screen. Queries are debounced by the ViewModel; each result shows where the match was
 * found (title/body/folder/tag) with a highlighted snippet.
 */
@Composable
fun SearchScreen(
    viewModel: SearchViewModel,
    onBack: () -> Unit,
    onOpenNote: (noteId: String, query: String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val colors = SuijianTheme.colors
    val focusRequester = remember { FocusRequester() }
    val keyboard = LocalSoftwareKeyboardController.current

    LaunchedEffect(Unit) { focusRequester.requestFocus() }

    Scaffold(
        modifier = modifier,
        containerColor = colors.background,
        topBar = {
            TopAppBar(
                title = {
                    OutlinedTextField(
                        value = state.query,
                        onValueChange = viewModel::onQueryChanged,
                        modifier = Modifier
                            .fillMaxWidth()
                            .focusRequester(focusRequester)
                            .semantics { contentDescription = "搜索笔记" },
                        placeholder = { Text("搜索标题、正文、文件夹或标签") },
                        singleLine = true,
                        shape = RoundedCornerShape(Radii.field),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = colors.borderStrong,
                            unfocusedBorderColor = colors.border,
                            focusedContainerColor = colors.surface,
                            unfocusedContainerColor = colors.surface,
                            cursorColor = colors.primary,
                        ),
                        trailingIcon = {
                            if (state.query.isNotEmpty()) {
                                IconButton(onClick = viewModel::clear, modifier = Modifier.size(TouchTarget.min)) {
                                    Icon(Icons.Outlined.Close, contentDescription = "清除搜索")
                                }
                            }
                        },
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                        keyboardActions = KeyboardActions(onSearch = { keyboard?.hide() }),
                    )
                },
                navigationIcon = {
                    IconButton(onClick = onBack, modifier = Modifier.size(TouchTarget.min)) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "返回笔记列表")
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = colors.background),
                windowInsets = WindowInsets.statusBars,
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
                state.query.isBlank() -> EmptyState(
                    title = "搜索你的笔记",
                    description = "可以搜索标题、正文、文件夹名称和标签。中文、英文和标点都会按原文匹配。",
                    icon = Icons.Outlined.Search,
                    modifier = Modifier.align(Alignment.TopCenter),
                )

                state.error != null -> EmptyState(
                    title = "搜索暂时不可用",
                    description = state.error!!,
                    icon = Icons.Outlined.SearchOff,
                    actionLabel = "重试",
                    onAction = viewModel::retry,
                )

                state.searching && state.results.isEmpty() -> Row(
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .padding(Spacing.xxl),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(18.dp),
                        strokeWidth = 2.dp,
                        color = colors.accent,
                    )
                    Spacer(Modifier.width(Spacing.md))
                    Text("正在搜索…", color = colors.textSecondary, style = MaterialTheme.typography.bodyMedium)
                }

                !state.searching && state.results.isEmpty() -> EmptyState(
                    title = "没有找到相关笔记",
                    description = "试试更短的关键词、检查错别字，或搜索文件夹和标签名称。",
                    icon = Icons.Outlined.SearchOff,
                    modifier = Modifier.align(Alignment.TopCenter),
                )

                else -> LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(bottom = 32.dp),
                ) {
                    item {
                        Row(
                            modifier = Modifier.padding(horizontal = Spacing.lg, vertical = Spacing.sm),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                "找到 ${state.results.size} 篇笔记",
                                style = MaterialTheme.typography.labelMedium,
                                color = colors.textTertiary,
                            )
                            if (state.searching) {
                                Spacer(Modifier.width(Spacing.sm))
                                CircularProgressIndicator(
                                    modifier = Modifier.size(12.dp),
                                    strokeWidth = 1.5.dp,
                                    color = colors.accent,
                                )
                            }
                        }
                    }
                    items(state.results, key = { it.note.id }) { result ->
                        SearchResultRow(
                            result = result,
                            query = state.query,
                            onClick = { onOpenNote(result.note.id, state.query) },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun SearchResultRow(result: SearchResult, query: String, onClick: () -> Unit) {
    val colors = SuijianTheme.colors
    val snippet = result.snippet(query)
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = Spacing.lg, vertical = Spacing.md),
    ) {
        Text(
            text = highlight(result.note.displayTitle, query, colors.accent),
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold,
            color = colors.textPrimary,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        if (snippet.isNotBlank()) {
            Spacer(Modifier.size(Spacing.xs))
            Text(
                text = highlight(snippet, query, colors.accent),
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
                TimeFormatter.listLabel(result.note.updatedAt),
                style = MaterialTheme.typography.bodySmall,
                color = colors.textTertiary,
            )
            if (result.matchedFolder != null) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        Icons.Outlined.Folder,
                        contentDescription = null,
                        tint = colors.textTertiary,
                        modifier = Modifier.size(12.dp),
                    )
                    Spacer(Modifier.width(2.dp))
                    Text(
                        result.matchedFolder,
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.textTertiary,
                    )
                }
            }
            if (result.matchedTags.isNotEmpty()) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        Icons.Outlined.Label,
                        contentDescription = "匹配标签",
                        tint = colors.textTertiary,
                        modifier = Modifier.size(12.dp),
                    )
                    Spacer(Modifier.width(2.dp))
                    Text(
                        result.matchedTags.joinToString("、") { "#${it.name}" },
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.textTertiary,
                    )
                }
            }
            Text(
                result.locationLabel(),
                style = MaterialTheme.typography.bodySmall,
                color = colors.textTertiary,
            )
        }
        Spacer(Modifier.size(Spacing.xs))
        Box(
            Modifier
                .fillMaxWidth()
                .heightIn(min = 0.5.dp)
                .background(colors.border),
        )
    }
}

private fun highlight(text: String, query: String, highlightColor: androidx.compose.ui.graphics.Color) =
    buildAnnotatedString {
        if (query.isBlank()) {
            append(text)
            return@buildAnnotatedString
        }
        val lower = text.lowercase()
        val needle = query.lowercase()
        var start = 0
        while (true) {
            val index = lower.indexOf(needle, start)
            if (index < 0) {
                append(text.substring(start))
                break
            }
            append(text.substring(start, index))
            withStyle(SpanStyle(fontWeight = FontWeight.SemiBold, color = highlightColor)) {
                append(text.substring(index, index + query.length))
            }
            start = index + query.length
        }
    }
