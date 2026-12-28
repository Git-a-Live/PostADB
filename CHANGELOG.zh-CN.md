# PostADB 更新日志

[![English](https://img.shields.io/badge/CHANGELOG-English-lightgrey.svg)](CHANGELOG.md) [![简体中文](https://img.shields.io/badge/CHANGELOG-%E7%AE%80%E4%BD%93%E4%B8%AD%E6%96%87-blue.svg)](#)

本项目的重要变更均记录在此文件中。

格式遵循 [Keep a Changelog](https://keepachangelog.com/zh-CN/1.1.0/)。

## [Unreleased]

## [2.2026.1229] - 2026-12-29

### 新增

- 外部 ADB 冲突提示：5037 端口被非 adb 进程监听、adb 服务端版本不匹配、守护进程启动失败或存在长驻外部 `adb` 客户端时，设备栏上方显示面板内提示横幅并提供“复制 PID / 复制命令”操作；之后 adb 调用成功时横幅在短暂延迟后自动消失。插件只做提示，不会结束进程或重启 adb 服务端。
- Settings 读写标签页：对 `system`、`secure`、`global` 命名空间提供结构化 `settings get`/`put`/`delete`/`list` 命令，支持可选的用户字段（留空指向 system 用户 0，支持数字 ID、`current` 与 `cur`），写入与删除前确认，带可配置上限的持久化历史，以及通过 `settings list <namespace>` 读取键值、可筛选并将选中项回填表单的**设备键值**弹窗。
- 设备控制新增：日间/夜间/跟随系统的昼夜模式选择（自定义定时与未知状态以当前状态文字显示）、不保留活动与关闭动画开发者开关、网络连接诊断（`dumpsys connectivity`）与网络流量统计（`dumpsys netstats detail`）调试操作，以及 Logcat 与 Profiler 跳转链接；不锁定屏幕开关更名为充电时不休眠。
- 发布流程：新增 `updateChangelog`、`updatePluginXmlChangeNotes` 与 `updatePluginXmlDescription` Gradle 任务及 Prepare Release 工作流（提升 `[Unreleased]` 条目、从 README.md 更新 `plugin.xml` change-notes 与 description、校验构建、提交到 `develop` 并合并到 `master`）；Release 工作流从标签解析版本并在构建前校验已准备好的发布元数据。

### 变更

- ADB 协调改为应用级：所有 IDE 项目窗口共享同一把 adb 互斥锁与同一个用户操作槽，不再按项目分别协调。
- AOSP 权限预设改为非中国大陆环境仅请求 Google 官方开发者文档站点；确认是中国大陆环境时并行请求 Google 官方站点与官方中文镜像，采用先返回成功的结果并取消另一个请求，几乎同时返回时优先采用官方站点结果。

### 修复

- `.aab` 与 `.apks` 的 bundletool 提示改为带必填参数的完整命令：先执行 `bundletool build-apks --bundle=<app>.aab --output=<app>.apks`，再执行 `bundletool install-apks --apks=<app>.apks`。
- 移除无效命令选项：`--grant-all-runtime-permissions` 安装开关（`-g` 已覆盖授予所有运行时权限）、`wm overscan`（Android 11 起已移除）与 `wm immersive`（AOSP `wm` 无此子命令）两种 Wm 指令类型。
- Settings 值按安全字符白名单决定是否加引号并转义反引号，允许 `put` 空值，非法用户 ID 在调用 adb 前拒绝，且 `settings` 错误输出单独识别，避免 `failure_*` 等键名被误判为错误。
- 昼夜模式将自定义定时与未知状态从跟随系统中区分出来，并支持从自定义定时切换到跟随系统。
- 全部设备开关与昼夜模式通过一条带分段标记的 adb shell 命令读取；组合读取失败时保留上一次快照。

## [2.2026.1227] - 2026-12-27

### 新增

- 采用 Android 机器人与 USB 线缆构成的新插件 Logo（`pluginIcon.svg`、`pluginIcon_dark.svg`）。

### 变更

- 模块拆分变更首批随 `2.2026.1227` 发布。

### 修复

- 使用 `java.awt.Insets` 替代内部 `JBInsets.emptyInsets()`，`verifyPlugin` 不再因内部 API 使用而失败。

## [2.2026.1226] - 2026-12-26

### 新增

- 结构化 Content Provider 构建器（`content` 的 query、insert、update、delete、call）与结构化权限构建器（`pm grant`/`pm revoke`），提供可过滤的 AOSP 权限预设列表，优先读取最高版本已安装 Android SDK，其次使用缓存或从 Android 官方开发者文档获取（中国大陆环境优先使用官方中文镜像）。
- 结构化输入手势构建器（点按、滑动、拖放、滚动、MotionEvent、按键事件、组合键、文本），可配置输入源、坐标、时长、按键、文本、附加选项与显示器 ID。
- 结构化 Wm 构建器（屏幕尺寸、屏幕密度、显示区域、缩放模式、沉浸模式、关闭锁屏），支持设置/重置与针对尺寸/密度/缩放的显示器 ID 目标。
- 按键事件、文本输入、Input、Intent 与 Deeplink 命令支持显示器 ID 目标；按键事件新增 `--longpress`、`--doubletap`、`--async` 选项、延迟/按住时长字段与冲突提示。
- APK/APKM/APKS 安装选项（`-r`、`-d`、`-g`、`-t`、`--grant-all-runtime-permissions`、`--instant`、`--force-sdk`、`--streaming`）、目标用户与 ABI 字段；包列表改为可过滤弹窗，操作选择器支持停用/启用与目标用户字段。
- 设备控制标签页：提供 Wi-Fi、移动数据、飞行模式、蓝牙、私网 DNS（含校验后的主机名输入行）、显示点按操作反馈、指针位置、强制 RTL 布局与不锁定屏幕等设备开关，状态从设备读取、切换前确认、切换后重新读取；方向键区；带确认的重启与关机；Running Devices 跳转链接；调试工具包括获取临时 Root、设置文件系统可写、设备系统信息（支持逐项复制）、生成 Bug 报告（保存到项目 `bugreports/` 目录）、ART 编译状态、电池状态与 Activity 快照。
- 自定义指令标签页：多行指令输入与输入提示、可选备注、在新建 IDE 终端标签页中执行、持久化指令列表（上限 100 条，拒绝重复指令），支持逐条执行/删除与带确认的批量删除。
- 除 Intent 与 Deeplink 外，Content、Permission、Input、Wm 与 Monkey 也可单独配置历史最大条数；支持将设置、历史与导入语言包打包为 zip 备份与恢复，恢复前二次确认将覆盖当前配置。
- 插件与工具窗口显示名称由 ADBToolsWithGUI 更名为 PostADB。
- 设置页底部新增项目主页链接，点击打开 GitHub 仓库。

### 变更

- 命令相关界面整合到**结构化指令**标签页，二级标签顺序为 Intent、权限、Monkey、Deeplink、输入（手势、按键事件、文本）、Wm、Content Provider、安装、操作、文件传输；原应用、远程控制与常用操作顶级标签页移除。
- 顶级标签页顺序为结构化指令、设备控制、自定义指令。
- 设备开关切换前需确认，切换后重新读取设备状态；取消确认时开关保持当前设备状态。
- 结构化命令通过统一结果对话框展示输出并支持复制；自定义指令与包操作提供状态与确认对话框。
- 项目拆分为分层 Gradle 模块（`:core`、`:domain`、`:adb`、`:ui`），合并进主插件 JAR；项目版本号改为 2.yyyy.MMdd。

### 修复

- 横向调整窗口大小时 +/- 按钮保持对齐。
- 设备栏标签与标签页边距和按钮描边对齐。
- 设备开关在切换选中设备后于 EDT 刷新状态；读取期间切换设备时丢弃旧设备状态快照；私网 DNS 主机名行不再与其他开关行重叠。
- 设备开关在确认前不再改变状态，同一次点击不再弹出相互冲突的确认对话框。
- 设备操作在未选择设备、抛出异常或 ADB 返回错误时会以红色状态文字提示，不再静默无响应；结果对话框中的失败摘要以及命令标签页的状态文字（安装、包列表、文件传输）中的错误同样以红色显示。
- ADB 作为项目级共享临界资源，由 `AdbCriticalSection` 统一协调：所有 adb 调用（用户操作、设备轮询、开关刷新、目录列表与 IP 连接）通过同一个 `withAdb` 互斥锁串行执行，嵌套 `withAdb` 调用通过协程锁令牌重入而不会死锁；同一时间只允许一个用户触发的操作占用用户操作槽，任何标签页中再次点击按钮或按键会立即以忙碌弹窗拒绝，不再排队；后台 adb 任务不会拒绝用户操作；生成 Bug 报告期间显示进行中状态。
- 设备开关、重启与关机的确认框显示设备名（`序列号 (型号)`）；确认后若选中设备已变更则取消执行并提示；开关在确认后、等待开关锁之前立即置忙。
- IP 连接在有用户操作执行期间会以忙碌提示拒绝连接；忽略重复点击连接；设备目录树丢弃过期加载回调。
- 解析得到的 adb 可执行文件路径按项目缓存，由 ADB 服务、设备管理与自定义指令终端共用；清理了未使用的界面资源键。
- 设备控制与结构化命令的失败场景（开关切换、快捷命令、系统信息、ART/电池/Activity 调试操作、Wm 与 Input 构建器）会显示可见反馈，不再静默失败。
- 权限预设移至 EDT 之外加载并处理销毁后的回调；配置备份/恢复与语言导入的文件读取移至后台线程；设备轮询在无监听者时暂停并缓存 ADB 路径；自定义指令解析 ADB 可执行文件路径并提示终端启动失败。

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
