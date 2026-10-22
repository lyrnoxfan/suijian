package com.suijian.notes.ui.about

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.suijian.notes.ui.theme.Spacing
import com.suijian.notes.ui.theme.SuijianTheme
import com.suijian.notes.ui.theme.TouchTarget

@Composable
fun PrivacyScreen(onBack: () -> Unit, modifier: Modifier = Modifier) {
    InfoPage(title = "隐私说明", onBack = onBack, modifier = modifier) {
        Section("一句话总结") {
            Body("随笺是一款完全离线的本地笔记应用。它不联网、没有账号、不收集分析数据，你的笔记只保存在这台设备上。")
        }
        Section("数据存放位置") {
            Body("笔记、文件夹、标签和图片附件保存在应用的私有目录中（Room/SQLite 数据库与应用专属文件目录）。其他应用无法直接读取。")
            Body("数据库本身未加密：如果设备已解锁并被他人取得，具备相应条件的人可能读取应用数据。请使用系统锁屏，并妥善保管导出的备份。")
        }
        Section("网络与权限") {
            Body("应用清单没有申请 INTERNET 权限，因此无法上传或下载任何内容。应用不请求通讯录、位置、麦克风或整个照片库的权限。")
            Body("插入图片时使用 Android Photo Picker，只有你明确选择的图片会被复制到应用私有目录。分享、导出与导入都通过系统界面由你主动选择文件位置。")
        }
        Section("备份与卸载") {
            Body("整库备份由你手动导出，文件保存在你选择的位置，不会自动上传。卸载应用或清除应用数据会永久删除设备上的笔记；请在卸载前先导出备份。")
            Body("系统云备份和设备迁移备份均已关闭，以免笔记在你不知情时离开设备。")
        }
        Section("第三方组件") {
            Body("应用使用 AndroidX、Jetpack Compose、Room 与 DataStore 等开源组件，详见「开源许可证」。这些组件不会在此应用中发起网络请求。")
        }
    }
}

@Composable
fun LicensesScreen(onBack: () -> Unit, modifier: Modifier = Modifier) {
    InfoPage(title = "开源许可证", onBack = onBack, modifier = modifier) {
        Section("随笺") {
            Body("版权所有 (c) 2026 随笺贡献者\n\n本项目以 Apache License 2.0 授权。你可以在项目仓库的 LICENSE 文件中查看完整条款。")
        }
        Section("主要第三方组件") {
            Body("AndroidX Core、Activity Compose、Lifecycle、Navigation —— Apache License 2.0")
            Body("Jetpack Compose、Material 3 —— Apache License 2.0")
            Body("Room、DataStore、WorkManager 相关依赖 —— Apache License 2.0")
            Body("Kotlin 与 kotlinx.coroutines、kotlinx.serialization —— Apache License 2.0")
            Body("JUnit、Robolectric、Turbine（仅测试）—— 各自项目的开源许可")
            Body("Material Icons —— Apache License 2.0")
        }
        Section("说明") {
            Body("以上组件均为开源软件，按原样提供，不附带任何明示或暗示担保。完整许可证文本可在各组件官方仓库中查阅。")
        }
    }
}

@Composable
private fun InfoPage(
    title: String,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    val colors = SuijianTheme.colors
    Scaffold(
        modifier = modifier,
        containerColor = colors.background,
        topBar = {
            TopAppBar(
                title = {
                    Text(title, modifier = Modifier.semantics { heading() })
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
                .navigationBarsPadding()
                .padding(horizontal = Spacing.lg),
        ) {
            content()
            Spacer(Modifier.size(Spacing.xxxl))
        }
    }
}

@Composable
private fun Section(title: String, content: @Composable () -> Unit) {
    Text(
        title,
        modifier = Modifier.padding(top = Spacing.xl, bottom = Spacing.sm),
        style = MaterialTheme.typography.titleMedium,
        fontWeight = FontWeight.SemiBold,
        color = SuijianTheme.colors.textPrimary,
    )
    content()
}

@Composable
private fun Body(text: String) {
    Text(
        text,
        modifier = Modifier.padding(bottom = Spacing.md),
        style = MaterialTheme.typography.bodyMedium.copy(lineHeight = 22.sp),
        color = SuijianTheme.colors.textSecondary,
    )
}
