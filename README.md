<div align="center">

# 随笺 · Suijian

**完全离线的 Android 笔记应用 —— 打开即写，内容只留在你的设备上。**

[![Android](https://img.shields.io/badge/Android-8.0%2B-3DDC84?logo=android&logoColor=white)](https://developer.android.com)
[![Kotlin](https://img.shields.io/badge/Kotlin-2.0.21-7F52FF?logo=kotlin&logoColor=white)](https://kotlinlang.org)
[![Compose](https://img.shields.io/badge/Jetpack%20Compose-Material%203-4285F4?logo=jetpackcompose&logoColor=white)](https://developer.android.com/jetpack/compose)
[![Room](https://img.shields.io/badge/Room-SQLite-003B57)](https://developer.android.com/training/data-storage/room)
[![Offline](https://img.shields.io/badge/Network-无联网权限-2F6B4F)](#)
[![License](https://img.shields.io/badge/License-Apache%202.0-blue.svg)](LICENSE)
[![Version](https://img.shields.io/badge/version-1.0.0-informational)](#)

</div>

---

随笺是一款安静、专注、完全离线的本地笔记应用：没有账号、没有云同步、没有广告，应用清单**不申请 `INTERNET` 权限**，因此技术上无法上传或下载任何内容。写作过程自动保存，你可以随时导出单篇 Markdown 或整库 ZIP 备份，并自行迁移到任意位置。

## ✨ 功能特性

- **首页与快速记录**：首屏即笔记列表，顶栏搜索 / 排序 / 设置，右下角一键新建；置顶与最近编辑分区，支持全部 / 已归档 / 回收站视图，可按文件夹与标签筛选。
- **Markdown 编辑器**：标题可留空，正文为 Markdown 源文本，编辑 / 预览随时切换；原生 Compose 预览支持粗体、斜体、删除线、行内代码、代码块、引用、列表、任务项与链接，不使用 WebView，拒绝执行 HTML / 脚本。
- **自动保存**：600ms 防抖，离开页面、切后台、旋转或结束编辑时立即落盘；明确区分「正在保存 / 已保存 / 保存失败 + 重试」，失败时草稿保留，新建空白笔记不落库。
- **查找与整理**：全文搜索标题、正文、文件夹名与标签并定位匹配位置；文件夹增删改、多标签管理、置顶 / 归档 / 回收站彼此独立，删除可撤销。
- **安全回收站**：删除先进回收站，可恢复到原文件夹或明确永久删除；**不自动清空**，升级、导入、重启都不会静默删除。
- **分享与文件**：接收其他应用的文本或图片，确认后保存；单篇导出与整库备份均通过系统 SAF 选择位置，不扫描设备文件系统。
- **备份与恢复**：整库 ZIP（`manifest.json` + `data.json` + `attachments/`）带版本号与 SHA-256；导入前完整校验并展示数量，写入在单个 Room 事务内完成，任何失败都保持原库不变。
- **个性化设置**：浅色 / 深色 / 跟随系统，编辑器字号 13–24sp，首页默认视图与排序均持久化。
- **无障碍与隐私**：所有图标按钮带 TalkBack 描述、触控目标 ≥48dp；关闭系统云备份与设备迁移备份（`allowBackup=false`）。

## 🧱 技术栈与架构

- **语言 / UI**：Kotlin 2.0.21 + Jetpack Compose（Material 3），单 `app` module。
- **存储**：Room（SQLite）本地数据库 + DataStore 保存设置；图片附件存于应用私有目录。
- **架构**：单向数据流 —— Compose UI → ViewModel（StateFlow）→ Repository → Room / DataStore；协程任务可取消，错误在 ViewModel 中转为用户可读状态。
- **依赖管理**：版本集中锁定于 `gradle/libs.versions.toml`（AGP 8.7.3、Compose BOM 2024.10.01、Room 2.6.1 等）；刻意不引入 Hilt、WebView 编辑器、后端同步 SDK。

## 🚀 快速开始与构建

**从 GitHub Actions 获取 APK（无需本地 Android 环境）**
1. 打开仓库 **Actions** → 选择最新一次绿色的 `Android CI` 运行；
2. 在页面底部 **Artifacts** 下载 `suijian-debug-apk`；
3. 解压得到 `app-debug.apk` 安装到手机（需允许安装未知来源应用）。

> 这是 Debug 构建，使用调试签名，并非应用商店发布包。

**本地构建（要求 JDK 17+ 与 Android SDK 35）**

```bash
./gradlew :app:testDebugUnitTest   # 单元 / UI 测试
./gradlew :app:lintDebug           # Android lint
./gradlew :app:assembleDebug       # 产物：app/build/outputs/apk/debug/app-debug.apk
```

`local.properties` 中的 `sdk.dir` 不纳入版本控制；CI 通过 `android-actions/setup-android` 提供 SDK。

## 📂 目录结构

```
suijian/
├── app/src/main/java/com/suijian/notes/
│   ├── data/        # Room 数据库、备份、附件存储、设置
│   ├── domain/      # 领域模型与 Markdown 解析
│   ├── ui/          # 首页 / 编辑器 / 搜索 / 设置 / 备份
│   └── util/        # 链接策略、时间格式化
├── app/schemas/     # 已提交的 Room schema
├── app/src/test/    # 单元与 UI 测试
├── gradle/          # 版本目录 libs.versions.toml
├── docs/            # 功能与测试说明
└── .github/workflows/  # Android CI
```

## 📄 许可与致谢

本项目基于 [Apache License 2.0](LICENSE) 开源。使用的 AndroidX、Jetpack Compose、Room、DataStore、kotlinx.coroutines 与 kotlinx.serialization 等第三方组件的许可，可在应用内「设置 → 开源许可证」查看。

- 笔记数据库**未加密**，私密性依赖 Android 应用沙箱与设备锁屏，请勿存放无法承担泄露风险的内容。
- 卸载应用或清除应用数据会删除设备上的笔记，**请务必在卸载前导出备份**；备份文件为普通 ZIP，不加密，请保存在可信位置。
- 详细数据处理说明见 [PRIVACY.md](PRIVACY.md) 与应用内「设置 → 隐私说明」。
