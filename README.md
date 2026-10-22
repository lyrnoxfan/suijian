# 随笺（Suijian）

一款安静、专注、完全离线的 Android 笔记应用。打开即写，自动保存，内容只留在你的设备上；你可以随时导出单篇 Markdown 或整库 ZIP 备份，并自行迁移。

- 原生 Kotlin + Jetpack Compose + Material 3，单 `app` module
- Room（SQLite）本地存储，DataStore 保存设置
- 最低 Android 8.0（API 26），targetSdk / compileSdk 35
- **不申请 INTERNET 权限**：没有账号、云同步、AI、分析或广告

> 当前版本：1.0.0（`versionCode 1`）。仅提供 Debug APK 构建产物，未上架应用商店。

---

## 功能

### 首页与快速记录
- 首屏即笔记列表；顶栏搜索、排序、设置，右下角「新建」一键进入编辑器
- 置顶分区 + 最近编辑分区，每条显示标题（空标题显示“无标题”）、正文预览、更新时间、文件夹与标签
- 全部 / 已归档 / 回收站三种视图；可按文件夹与标签筛选
- 排序：最近编辑、创建时间、标题；排序与主题等设置持久保存
- 空列表、空搜索、无筛选结果、加载失败都有可执行的下一步

### 编辑器
- 标题可留空，正文为 Markdown 源文本；编辑 / 预览切换，编辑始终保留原始文本
- 原生 Compose 预览：标题、粗体、斜体、删除线、行内代码、代码块、引用、无序/有序列表、任务项、链接
- 不使用 WebView，不执行 HTML/脚本；`javascript:`、`data:`、`file:`、`intent:` 等链接被拒绝并给出说明
- Photo Picker 插图，复制到应用私有目录；删除笔记时按引用清理附件
- 自动保存：600ms 防抖；离开页面、切后台、旋转或结束编辑时立即 flush
- 状态严格区分「正在保存…」/「已保存」/「保存失败 + 重试」，失败时草稿保留在编辑器中
- 新建空白笔记不落库，输入后才创建记录；进程被回收后恢复未确认草稿
- 撤销/重做（文本编辑与粘贴）、复制正文、分享、导出单篇 Markdown
- 编辑器内可直接增减字号，设置中也有 13–24sp 档位；大字体与窄屏下工具栏、正文不重叠

### 查找与整理
- 搜索标题、正文、文件夹名、标签；300ms 防抖；中文、大小写、空格与标点按原文处理
- 结果显示标题、摘要与匹配位置（标题/正文/文件夹/标签），点击跳转并定位到正文匹配处
- 文件夹创建 / 重命名 / 删除；删除前说明笔记数量，并让用户选择「保留笔记」或「移入回收站」
- 多标签管理，可从笔记移除或删除标签，均不删除笔记
- 置顶、归档、移入回收站彼此独立；删除提供「撤销」Snackbar
- 回收站可恢复到原文件夹或明确永久删除；**不自动清空**，升级、导入、重启都不会静默删除

### 分享与文件
- 接收其他应用的纯文本（预览后一键保存为新笔记）
- 接收图片时先展示类型与来源名称，确认后才复制进私有存储并新建笔记
- 文件不可读、权限失效时说明原因且不假装成功；文本部分会保留在页面中
- 单篇导出与整库备份均通过系统 SAF 选择位置，不扫描设备文件系统

### 备份与恢复
- 整库 ZIP：`manifest.json` + `data.json` + `attachments/`，包含格式版本、导出时间、数量、SHA-256
- 导入前完整解析与校验，并展示笔记/文件夹/标签/附件数量与重复项数量
- 默认「合并并跳过重复 ID」；可选「作为副本导入」（重新生成笔记与附件 ID）
- 所有写入在一个 Room 事务中完成；任何失败（损坏、缺附件、哈希不符、ZIP 路径穿越、异常大文件、未知版本）都拒绝且**原库不变**
- 导入完成摘要分别显示：新增、作为副本导入、跳过、失败
- 旧版本/未来版本不会被当作空库导入；图片附件 SHA-256 逐项校验

### 设置
- 浅色 / 深色 / 跟随系统
- 编辑器字号、首页默认视图与默认排序（DataStore 持久化）
- 备份与恢复入口、隐私说明、开源许可证、应用版本
- 页面中的每一项都已实现，无占位开关

---

## 视觉与无障碍

| 语义色 | 浅色 | 深色 |
| --- | --- | --- |
| 背景 | `#F7F6F2` 暖白 | `#16201C` |
| 表面 | `#FFFDF9` | `#1D2924` |
| 正文 | `#26332E` 深墨绿 | `#E8EDE9` |
| 次级正文 | `#556E61`（5.12:1） | `#AFC3B8` |
| 实心主按钮 | `#2F6B4F`（白字 6.19:1，WCAG AA） | `#A8C7B7`（深字 9.16:1） |
| 品牌强调 | `#668575` 鼠尾草绿 | `#8FBFA4` |
| 提示容器 | `#DCE8EA` 雾蓝 | `#2E4037` |
| 警告/需注意 | `#A5513A`（白底 5.39:1） | `#D89A86` |

- `#668575` 与白字对比度约 4.06:1，仅用于大号强调与图标；实心按钮使用更深一阶的 `#2F6B4F`
- 陶土色 `#C97862` 原值对比度不足，文字/警示状态改用加深的 `#A5513A`；原色仅作点缀
- 颜色、字号、间距、圆角、阴影、动画时长集中在 `ui/theme/Tokens.kt`
- 按钮 14dp 圆角，卡片 16dp，筛选标签与开关为胶囊形；无渐变与荧光色
- 所有图标按钮都有 TalkBack 描述；触控目标 ≥48dp；置顶/归档/保存失败均同时用图标 + 文字表达
- 使用系统区域设置格式化日期时间；数据库保存 UTC epoch millis

---

## 技术结构

```
app/src/main/java/com/suijian/notes/
├── MainActivity.kt              # Compose 入口、分享 intent 接收
├── SuijianApplication.kt        # 手写依赖容器（未用 Hilt）
├── data/
│   ├── db/                      # Room 实体、DAO、版本迁移（禁止 destructive）
│   ├── backup/                  # 版本化 ZIP、校验、导入事务、单篇导出
│   ├── NoteRepository.kt        # 笔记/文件夹/标签业务规则
│   ├── AttachmentStore.kt       # 私有附件存储与 SHA-256
│   └── SettingsRepository.kt    # DataStore
├── domain/                      # 领域模型 + Markdown 解析（无 Android 依赖）
├── ui/
│   ├── home/ editor/ search/    # 页面与 ViewModel
│   ├── settings/ backup/ share/
│   ├── components/ theme/       # 共享组件与 design tokens
│   └── SuijianApp.kt            # Navigation Compose 路由
└── util/                        # LinkPolicy、时间格式化
```

- 单向数据流：Compose UI → ViewModel（StateFlow）→ Repository → Room / DataStore
- 协程任务可取消；错误在 ViewModel 中转成用户可读的状态或事件
- Room 版本 2；`app/schemas/` 已提交 v1、v2 导出 schema，`MigrationTest` 按真实 schema 升级
- 日志不输出标题、正文、图片路径或备份内容
- 合并清单无网络或用户数据权限；仅含 AndroidX 自动添加的 `DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION`（应用内动态广播，不导出）
- 关闭系统云备份与设备迁移备份（`allowBackup=false`），避免笔记在用户不知情时离开设备

### 关键依赖选择

| 依赖 | 版本 | 说明 |
| --- | --- | --- |
| Android Gradle Plugin | 8.7.3 | 稳定版，兼容 Gradle 8.9 / JDK 17 |
| Gradle Wrapper | 8.9 | 固定发行包，CI 可复现 |
| Kotlin | 2.0.21 | Compose Compiler Gradle 插件同版本 |
| KSP | 2.0.21-1.0.28 | Room 注解处理 |
| Compose BOM | 2024.10.01 | 统一 Compose / Material3 版本 |
| Room | 2.6.1 | 支持 KSP 与 Flow |
| DataStore Preferences | 1.1.1 | 设置持久化 |
| Navigation Compose | 2.8.4 | 页面导航 |
| kotlinx.serialization | 1.7.3 | 备份 JSON，无 Gson/反射依赖 |
| Robolectric + JUnit4 | 4.14.1 / 4.13.2 | JVM 上运行数据与 UI 测试 |

刻意未引入：Hilt、WebView 编辑器、后端/同步 SDK、动画库、数据库加密库。依赖均为稳定版本且锁定在 `gradle/libs.versions.toml`。

---

## 构建与安装

### 从 GitHub Actions 获取 APK（无需本地 Android 环境）
1. 打开仓库 → **Actions** → 选择最新一次绿色的 `Android CI` 运行
2. 在页面底部 **Artifacts** 下载 `suijian-debug-apk`
3. 解压得到 `app-debug.apk`，传到手机安装（需允许“安装未知来源应用”）
4. 这是 Debug 构建，使用调试签名，**不是** Google Play 发布包

Actions 依次运行：单元/UI/启动测试 → Android lint → `assembleDebug`。仅当全部成功后上传 APK（保留 30 天），测试与 lint 报告保留 14 天。

### 本地构建（可选，要求 JDK 17+ 与 Android SDK 35）
```bash
./gradlew :app:testDebugUnitTest   # 88 项测试
./gradlew :app:lintDebug
./gradlew :app:assembleDebug       # app/build/outputs/apk/debug/app-debug.apk
```

`local.properties` 中的 `sdk.dir` 不会提交到仓库；CI 通过 `android-actions/setup-android` 提供 SDK。

---

## 数据与隐私

- 笔记数据库未加密；私密性依赖 Android 应用沙箱与设备锁屏。请不要在笔记中存放你无法承担泄露风险的内容
- 卸载应用或清除应用数据会删除设备上的笔记；**请在卸载前导出备份**
- 备份文件本身是普通 ZIP，未加密，请保存在你信任的位置
- 详细说明见应用内「设置 → 隐私说明」与 [PRIVACY.md](PRIVACY.md)

## 未实现 / 不属于首版
- 云同步、账号、协作、AI、联网导入、订阅、广告、分析
- 全库覆盖/清空导入模式（按需求首版不提供）
- 多语言翻译（代码与资源已为后续本地化预留结构，界面当前为简体中文）
- Play Store 发布、签名密钥与商店打包

## 已验证的设备行为

在 Android 13（API 33）模拟器上安装 Debug APK，并开启飞行模式完成了以下冒烟检查：

- 首次启动直接显示空状态与「新建第一篇笔记」
- 新建笔记并输入标题/正文后，界面显示「已保存」；直接查询应用数据库确认内容已落盘
- 编辑/预览切换正常
- 搜索命中标题并显示匹配位置，点击可打开笔记
- 溢出菜单「移到回收站」后出现「撤销」；点击撤销后数据库 `deletedAt` 恢复为空，笔记回到列表中

自动化测试另含 `MainActivityLaunchTest`，用生产依赖图启动真实 `MainActivity`，防止 ViewModel 工厂等运行时装配问题回归。

## 截图
本仓库未附带伪造截图。可在安装 Debug APK 后自行截图；界面以首页与编辑器为主，无营销页。

## 许可证
[Apache License 2.0](LICENSE)。第三方组件许可见应用内「设置 → 开源许可证」。
