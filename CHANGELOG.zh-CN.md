# PostADB 更新日志

[![English](https://img.shields.io/badge/CHANGELOG-English-lightgrey.svg)](CHANGELOG.md) [![简体中文](https://img.shields.io/badge/CHANGELOG-%E7%AE%80%E4%BD%93%E4%B8%AD%E6%96%87-blue.svg)](#)

本项目的重要变更均记录在此文件中。

格式遵循 [Keep a Changelog](https://keepachangelog.com/zh-CN/1.1.0/)。

## [未发布]

### 新增

- 结构化 Content Provider 构建器（`content` 的 query、insert、update、delete、call）与结构化权限构建器（`pm grant`/`pm revoke`），提供可过滤的 AOSP 权限预设列表，优先读取最高版本已安装 Android SDK，其次使用缓存或从 Android 官方开发者文档获取（中国大陆环境优先使用官方中文镜像）。
- 结构化输入手势构建器（点按、滑动、拖放、滚动、MotionEvent、按键事件、组合键、文本），可配置输入源、坐标、时长、按键、文本、附加选项与显示器 ID。
- 结构化 Wm 构建器（屏幕尺寸、屏幕密度、显示区域、缩放模式、沉浸模式、关闭锁屏），支持设置/重置与针对尺寸/密度/缩放的显示器 ID 目标。
- 按键事件、文本输入、Input、Intent 与 Deeplink 命令支持显示器 ID 目标；按键事件新增 `--longpress`、`--doubletap`、`--async` 选项、延迟/按住时长字段与冲突提示。
- APK/APKM/APKS 安装选项（`-r`、`-d`、`-g`、`-t`、`--grant-all-runtime-permissions`、`--instant`、`--force-sdk`、`--streaming`）、目标用户与 ABI 字段；包列表改为可过滤弹窗，操作选择器支持停用/启用与目标用户字段。
- 设备控制标签页：提供 Wi-Fi、移动数据、飞行模式、蓝牙、私网 DNS（含校验后的主机名输入行）、显示点按操作反馈、指针位置、强制 RTL 布局与不锁定屏幕等设备开关，状态从设备读取、切换前确认、切换后重新读取；方向键区；带确认的重启与关机；Running Devices 跳转链接；调试工具包括获取临时 Root、设置文件系统可写、本机系统信息（支持逐项复制）、生成 Bug 报告（保存到项目 `bugreports/` 目录）、ART 编译状态、电池状态与 Activity 快照。
- 自定义指令标签页：多行指令输入与输入提示、可选备注、在新建 IDE 终端标签页中执行、持久化指令列表（上限 100 条，拒绝重复指令），支持逐条执行/删除与带确认的批量删除。
- 除 Intent 与 Deeplink 外，Content、Permission、Input、Wm 与 Monkey 也可单独配置历史最大条数；支持将设置、历史与导入语言包打包为 zip 备份与恢复，恢复前二次确认将覆盖当前配置。
- 插件与工具窗口显示名称由 ADBToolsWithGUI 更名为 PostADB。
- 设置页底部新增项目主页链接，点击打开 GitHub 仓库。

### 变更

- 命令相关界面整合到**结构化指令**标签页，二级标签顺序为 Intent、权限、Monkey、Deeplink、输入（手势、按键事件、文本）、Wm、Content Provider、安装、操作、文件传输；原应用、远程控制与常用操作顶级标签页移除。
- 顶级标签页顺序为结构化指令、设备控制、自定义指令。
- 设备开关切换前需确认，切换后重新读取设备状态；取消确认会恢复为设备实际状态。
- 结构化命令通过统一结果对话框展示输出并支持复制；自定义指令与包操作提供状态与确认对话框。
- 插件构建时从 CHANGELOG 对应版本段落生成 change-notes；新增 GitHub Actions 工作流用于构建、验证与发布，CI 使用官方仓库、本地构建使用中国大陆镜像。

### 修复

- 横向调整窗口大小时 +/- 按钮保持对齐。
- 设备栏标签与标签页边距和按钮描边对齐。

## [1.2026.1225] - 2026-12-25

### 新增

- 内置英文、简体中文、法语与俄语界面资源，启动时自动检测系统语言（不支持的语言回退英文），并在设置中提供手动语言选择。
- 外部语言包导入：存放在 IDE 配置目录（`postADB/languages/`）下的 UTF-8 `.properties` 文件可叠加覆盖内置资源，无需重新构建插件即可出现在语言选择器中；导入前会校验模板的 `MessageFormat` 格式。
- 设置页导出语言模板，生成当前系统语言（或英文）的 UTF-8 配置文件作为翻译起点。
- 支持分包 APK 归档安装：`.apkm` 与 `.apks` 文件解压到临时目录后通过 `adb install-multiple -r` 安装；识别 bundletool APK 集与 `.aab` 包并给出可操作的提示。
- **命令（Commands）**标签页：自定义命令控制台（多行可滚动输入框，接受 Shell 命令或完整 `adb` 命令并支持引号感知分词，输入时从命令历史与已保存命令自动补全，持久化历史，支持已保存命令按钮与删除）、结构化 Deeplink 构建器，以及结构化 Monkey 压测构建器（包名、事件数、随机种子、事件间隔、详细级别、忽略崩溃/超时开关、附加选项，以及停止/复制/历史）。
- 设备标签页文件传输：通过文件选择器或拖放将本地文件推送到设备路径，提供设备目录树选择与设备资源管理器启动入口。
- 设备标签页快捷操作新增获取临时 Root（`adb root`）与设置文件系统可写（`adb remount`），并为快捷命令增加状态反馈。
- 新增 Monkey 默认调试项设置（忽略崩溃 / 忽略超时）与 Monkey 历史最大条数；Monkey 面板会显示设置中的默认状态。
- 按钮溢出悬停提示：仅当按钮文案因宽度被截断时，悬停显示完整文案。
- 设备标签页提供方向键与系统按键按钮、基于已安装 Android SDK 的 KEYCODE 补全手动按键输入，以及带持久化历史的文本输入。

### 变更

- 「远程控制」标签页更名为**命令（Commands）**，标签页顺序为 应用、命令、设备；命令标签页内依次为 Deeplink、Monkey、自定义命令。
- 按键事件与文本输入从命令标签页迁移至设备标签页。
- 分包 APK 安装、包操作与 Intent 发送保留在应用标签页，功能流程不变。
- 设备快捷命令及其他 ADB 操作在失败时会展示输出（非零退出码、超时、`Failure [` 卸载结果），不再静默或误报成功。
- 长耗时操作使用独立超时（安装/推送 300 秒，Monkey 600 秒）。

### 修复

- 插件类按 Java 21 编译，确保在最低支持版本 Android Studio 2025.3（JBR 21）上可正常加载，不再触发 `UnsupportedClassVersionError`。
- ADB 进程输出上限为 1 MiB 并附带截断提示，避免 `adb shell logcat` 等命令造成内存无限增长。
- 取消或超时 ADB 操作时会终止整个进程树并关闭 reader 流，避免串行 ADB 队列被阻塞。
- `CancellationException` 不再被转换为 `ERROR:` 输出，而是继续向上传播。
- 提示信息改用标准 Swing HTML，不再依赖 262 独有的 `com.intellij.ide.setToolTipText` 扩展，使插件可在 Android Studio 253 上编译与验证。
- 空的 KEYCODE 目录（尚未安装 Android SDK Platform 时）不再被缓存，SDK 就绪后补全可恢复。
- 工具窗口刷新与设置页的创建/应用流程增加异常保护并记录日志。

## [1.2026.1224] - 2026-12-24

首个版本。

### 新增

- Android Studio 中的可视化 ADB Tools 工具窗口：设备选择栏、自动设备轮询刷新，以及用于无线调试的 Connect by IP。
- 遥控标签页：方向键与系统按键按钮、基于已安装 Android SDK 的 KEYCODE 补全手动按键输入，以及带持久化历史的文本发送。
- 手动按键输入支持补全标签、完整或简短的 KEYCODE 名称与数字键码，并在发送前解析为键值。
- 设备标签页：熄屏、唤醒、旋转、日间/夜间模式、Wi-Fi、移动数据、布局边界与重启等快捷命令；带历史与复制操作的结构化 Deeplink 构建器；带输出显示的 Shell 命令控制台。
- 应用标签页：通过文件选择器或拖放安装 APK、第三方包列表、包操作（启动、强行停止、清除数据、卸载），以及支持带类型 extras 的通用 Intent 发送器（广播、启动 Activity、启动 Service、启动前台 Service）。
- Intent 命令的复制、发送与历史操作，并兼容历史保存的广播记录。
- 手动编辑输入的持久化下拉历史，覆盖 APK 路径、Intent 字段与 extras、包名、Deeplink 字段、Shell 命令与连接 IP 地址。
- Other Settings 下的设置页，用于配置 Intent 与 Deeplink 历史最大条数。
- 文本输入占位提示，以及工具窗口初始化失败时的降级界面。
- 基于协程的串行 ADB 命令执行，具备进程输出排空、超时与失败隔离。
