package com.suijian.notes.ui.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.outlined.Backup
import androidx.compose.material.icons.outlined.DarkMode
import androidx.compose.material.icons.outlined.FormatSize
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.LightMode
import androidx.compose.material.icons.outlined.PrivacyTip
import androidx.compose.material.icons.outlined.SettingsBrightness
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
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.suijian.notes.BuildConfig
import com.suijian.notes.data.SettingsRepository
import com.suijian.notes.domain.NoteFilter
import com.suijian.notes.domain.SortOrder
import com.suijian.notes.domain.ThemeMode
import com.suijian.notes.ui.components.InlineNotice
import com.suijian.notes.ui.components.SecondaryButton
import com.suijian.notes.ui.components.SectionLabel
import com.suijian.notes.ui.home.sortLabel
import com.suijian.notes.ui.theme.Radii
import com.suijian.notes.ui.theme.Spacing
import com.suijian.notes.ui.theme.SuijianTheme
import com.suijian.notes.ui.theme.TouchTarget
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.imePadding

@Composable
fun SettingsScreen(
    viewModel: SettingsViewModel,
    onBack: () -> Unit,
    onOpenBackup: () -> Unit,
    onOpenPrivacy: () -> Unit,
    onOpenLicenses: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val colors = SuijianTheme.colors

    Scaffold(
        modifier = modifier,
        containerColor = colors.background,
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        "设置",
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
            SectionLabel("外观")
            SettingsCard {
                Text("主题", style = MaterialTheme.typography.bodyLarge, color = colors.textPrimary)
                Spacer(Modifier.size(Spacing.sm))
                Row(horizontalArrangement = Arrangement.spacedBy(Spacing.sm)) {
                    ThemeOption(
                        label = "跟随系统",
                        icon = Icons.Outlined.SettingsBrightness,
                        selected = settings.themeMode == ThemeMode.SYSTEM,
                        onClick = { viewModel.setTheme(ThemeMode.SYSTEM) },
                    )
                    ThemeOption(
                        label = "浅色",
                        icon = Icons.Outlined.LightMode,
                        selected = settings.themeMode == ThemeMode.LIGHT,
                        onClick = { viewModel.setTheme(ThemeMode.LIGHT) },
                    )
                    ThemeOption(
                        label = "深色",
                        icon = Icons.Outlined.DarkMode,
                        selected = settings.themeMode == ThemeMode.DARK,
                        onClick = { viewModel.setTheme(ThemeMode.DARK) },
                    )
                }
                Spacer(Modifier.size(Spacing.lg))
                Text("编辑器文字大小", style = MaterialTheme.typography.bodyLarge, color = colors.textPrimary)
                Text(
                    "${settings.editorFontSizeSp.toInt()} sp · 仅影响笔记编辑与预览，遵循系统字体缩放",
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.textSecondary,
                )
                Spacer(Modifier.size(Spacing.sm))
                Row(
                    horizontalArrangement = Arrangement.spacedBy(Spacing.xs),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    SettingsRepository.FONT_STEPS.forEach { size ->
                        val selected = size == settings.editorFontSizeSp
                        Surface(
                            shape = RoundedCornerShape(Radii.pill),
                            color = if (selected) colors.primaryContainer else colors.surface,
                            border = androidx.compose.foundation.BorderStroke(
                                1.dp,
                                if (selected) colors.primary else colors.border,
                            ),
                            modifier = Modifier
                                .size(TouchTarget.min)
                                .clip(RoundedCornerShape(Radii.pill))
                                .clickable(role = Role.RadioButton) { viewModel.setFontSize(size) },
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Text(
                                    size.toInt().toString(),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = if (selected) colors.onPrimaryContainer else colors.textSecondary,
                                )
                            }
                        }
                    }
                }
                Spacer(Modifier.size(Spacing.sm))
                Text(
                    "示例：随笺让记录安静而可靠。",
                    fontSize = settings.editorFontSizeSp.sp,
                    color = colors.textPrimary,
                    lineHeight = (settings.editorFontSizeSp + 9).sp,
                )
            }

            SectionLabel("首页默认")
            SettingsCard {
                Text("默认视图", style = MaterialTheme.typography.bodyLarge, color = colors.textPrimary)
                Spacer(Modifier.size(Spacing.sm))
                Row(horizontalArrangement = Arrangement.spacedBy(Spacing.sm)) {
                    FilterOption("全部", settings.defaultFilter == NoteFilter.ALL) {
                        viewModel.setDefaultFilter(NoteFilter.ALL)
                    }
                    FilterOption("已归档", settings.defaultFilter == NoteFilter.ARCHIVED) {
                        viewModel.setDefaultFilter(NoteFilter.ARCHIVED)
                    }
                }
                Spacer(Modifier.size(Spacing.lg))
                Text("默认排序", style = MaterialTheme.typography.bodyLarge, color = colors.textPrimary)
                Spacer(Modifier.size(Spacing.sm))
                Row(horizontalArrangement = Arrangement.spacedBy(Spacing.sm)) {
                    SortOrder.entries.forEach { order ->
                        FilterOption(sortLabel(order), settings.defaultSort == order) {
                            viewModel.setDefaultSort(order)
                        }
                    }
                }
            }

            SectionLabel("数据")
            SettingsCard {
                SettingsRow(
                    icon = Icons.Outlined.Backup,
                    title = "备份与恢复",
                    subtitle = "导出整库 ZIP 备份、导入备份或查看导入摘要",
                    onClick = onOpenBackup,
                )
                InlineNotice(
                    text = "笔记保存在本机应用私有目录，未加密。卸载应用或清除数据会删除笔记。请定期导出备份并自行妥善保管。",
                    modifier = Modifier.padding(top = Spacing.sm),
                )
            }

            SectionLabel("关于")
            SettingsCard {
                SettingsRow(
                    icon = Icons.Outlined.PrivacyTip,
                    title = "隐私说明",
                    subtitle = "无网络权限、无账号、无分析追踪",
                    onClick = onOpenPrivacy,
                )
                SettingsRow(
                    icon = Icons.Outlined.Info,
                    title = "开源许可证",
                    subtitle = "Apache License 2.0 与第三方库",
                    onClick = onOpenLicenses,
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = Spacing.sm),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        Icons.Outlined.Info,
                        contentDescription = null,
                        tint = colors.textTertiary,
                        modifier = Modifier.size(20.dp),
                    )
                    Spacer(Modifier.width(Spacing.md))
                    Text("应用版本", modifier = Modifier.weight(1f), color = colors.textPrimary)
                    Text(BuildConfig.VERSION_NAME, color = colors.textSecondary)
                }
            }
            Spacer(Modifier.padding(bottom = Spacing.xxl))
        }
    }
}

@Composable
private fun SettingsCard(content: @Composable () -> Unit) {
    val colors = SuijianTheme.colors
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = Spacing.lg, vertical = Spacing.xs),
        shape = RoundedCornerShape(Radii.card),
        color = colors.surface,
    ) {
        Column(Modifier.padding(Spacing.lg)) { content() }
    }
}

@Composable
private fun ThemeOption(label: String, icon: ImageVector, selected: Boolean, onClick: () -> Unit) {
    val colors = SuijianTheme.colors
    Surface(
        shape = RoundedCornerShape(Radii.button),
        color = if (selected) colors.primaryContainer else colors.surface,
        border = androidx.compose.foundation.BorderStroke(1.dp, if (selected) colors.primary else colors.border),
        modifier = Modifier
            .heightIn(min = TouchTarget.min)
            .clip(RoundedCornerShape(Radii.button))
            .clickable(role = Role.RadioButton) { onClick() },
    ) {
        Row(
            modifier = Modifier.padding(horizontal = Spacing.md, vertical = Spacing.sm),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                icon,
                contentDescription = null,
                tint = if (selected) colors.onPrimaryContainer else colors.textSecondary,
                modifier = Modifier.size(16.dp),
            )
            Spacer(Modifier.width(Spacing.xs))
            Text(
                label,
                style = MaterialTheme.typography.bodySmall,
                color = if (selected) colors.onPrimaryContainer else colors.textSecondary,
            )
        }
    }
}

@Composable
private fun FilterOption(label: String, selected: Boolean, onClick: () -> Unit) {
    val colors = SuijianTheme.colors
    Surface(
        shape = RoundedCornerShape(Radii.pill),
        color = if (selected) colors.primaryContainer else colors.surface,
        border = androidx.compose.foundation.BorderStroke(1.dp, if (selected) colors.primary else colors.border),
        modifier = Modifier
            .heightIn(min = 40.dp)
            .clip(RoundedCornerShape(Radii.pill))
            .clickable(role = Role.RadioButton) { onClick() },
    ) {
        Row(
            modifier = Modifier.padding(horizontal = Spacing.md, vertical = Spacing.sm),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (selected) {
                Icon(
                    Icons.Filled.Check,
                    contentDescription = "已选择",
                    tint = colors.onPrimaryContainer,
                    modifier = Modifier.size(14.dp),
                )
                Spacer(Modifier.width(Spacing.xs))
            }
            Text(
                label,
                style = MaterialTheme.typography.bodySmall,
                color = if (selected) colors.onPrimaryContainer else colors.textSecondary,
            )
        }
    }
}

@Composable
private fun SettingsRow(icon: ImageVector, title: String, subtitle: String, onClick: () -> Unit) {
    val colors = SuijianTheme.colors
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = TouchTarget.min)
            .clip(RoundedCornerShape(Radii.field))
            .clickable(role = Role.Button, onClick = onClick)
            .padding(vertical = Spacing.sm),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, contentDescription = null, tint = colors.textSecondary, modifier = Modifier.size(20.dp))
        Spacer(Modifier.width(Spacing.md))
        Column(Modifier.weight(1f)) {
            Text(title, color = colors.textPrimary, style = MaterialTheme.typography.bodyLarge)
            Text(subtitle, color = colors.textSecondary, style = MaterialTheme.typography.bodySmall)
        }
        Icon(
            Icons.AutoMirrored.Filled.KeyboardArrowRight,
            contentDescription = null,
            tint = colors.textTertiary,
            modifier = Modifier.size(20.dp),
        )
    }
}
