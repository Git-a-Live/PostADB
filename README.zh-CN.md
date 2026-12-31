# PostADB

[![English](https://img.shields.io/badge/README-English-lightgrey.svg)](README.md) [![简体中文](https://img.shields.io/badge/README-%E7%AE%80%E4%BD%93%E4%B8%AD%E6%96%87-blue.svg)](#)

[![JetBrains Marketplace](https://img.shields.io/badge/JetBrains_Marketplace-PostADB-orange)](https://plugins.jetbrains.com/plugin/37844-postadb) [![Version](https://img.shields.io/jetbrains/plugin/v/37844?label=version)](https://plugins.jetbrains.com/plugin/37844-postadb/versions) [![Downloads](https://img.shields.io/jetbrains/plugin/d/37844?label=downloads)](https://plugins.jetbrains.com/plugin/37844-postadb)

PostADB 为 Android Studio 提供可视化的 ADB 控制面板。无需离开 IDE 或在终端中手动输入命令，即可控制已连接的设备与模拟器、切换设备开关、运行调试操作、构建并执行结构化 ADB 命令、管理已安装应用与文件，并保存可复用的自定义指令。

## 功能

- **设备选择栏**：列出当前可见的 ADB 设备，随设备轮询保持当前选择同步；支持通过 **Connect by IP** 进行无线调试连接（连接结果直接显示在对话框内，成功后刷新设备列表、选中新设备并关闭对话框）；支持对选中的 TCP/IP 设备（`host:port`）经确认后执行**断开**。USB 与模拟器设备以及未选中设备时不提供断开操作，`adb disconnect` 失败会以错误对话框提示。
- **结构化指令（Structured Commands）标签页**：
  - **Intent**：结构化发送器，支持 `am broadcast`、`am start`、`am startservice` 与 `am start-foreground-service`，可填写 Action、Data、MIME Type、Category、Component、Package、Flags、Options 与显示器 ID，并动态添加带类型的 extras（`--es`、`--esn`、`--ez`、`--ei`、`--el`、`--ef`、`--ed`、`--eu`、`--ecn`、`--eia`、`--ela`、`--efa`、`--esa`），增删行使用统一按钮。提供发送、复制与历史记录操作。
  - **权限（Permissions）**：通过 `pm grant`、`pm revoke` 授权或撤销权限，可填写包名、权限与用户，并提供可过滤的 AOSP 权限预设列表（优先读取最高版本已安装 Android SDK，其次使用缓存或 Android 官方开发者文档；非中国大陆环境仅请求 Google 官方站点，确认是中国大陆环境时并行请求 Google 官方站点与官方中文镜像，采用先返回成功的结果并取消另一个请求，几乎同时返回时优先采用官方站点结果）。提供应用、复制与历史记录操作。
  - **Monkey**：结构化压测构建器（包名、事件数、随机种子、事件间隔、详细级别、忽略崩溃/忽略超时开关），附加选项改为结构化选项行：34 个 AOSP `monkey` 选项（本地化说明与取值输入框，布尔开关自动禁用取值输入框，支持自定义选项，增删行使用统一按钮）。支持运行、停止、复制与历史记录。
  - **Deeplink**：结构化 Deeplink 构建器（Action、Scheme、Host、Path、键/值形式的 Query 参数行（带增删按钮）、显示器 ID 与附加选项（`-p`、`-n`、`-f`、`-W` 等，追加在 `-d` URI 之后）），支持启动、复制与历史记录；启动时执行包含 `--display` 与附加选项的完整 `am start` 命令。
  - **手势输入（Gesture Input）**：结构化手势构建器（点按、滑动、拖放、滚动、MotionEvent），可配置输入源、坐标、时长、动作与显示器 ID；提供运行、复制与历史记录操作。
  - **按键输入（Key Input）**：支持单键与组合键两种模式。单键发送 `input [-d] keyevent`，支持基于已安装 Android SDK 的 `KEYCODE_*` 补全、`--longpress`/`--doubletap`/`--async` 选项、延迟与按住时长字段（附冲突提示）；组合键发送 `input [-d] keycombination [-t <毫秒>] <键> <键>...`，隐藏仅单键可用的选项、复用按住时长字段作为 `-t`、按空白逐个补全 `KEYCODE_*` 名称，并要求至少两个键码（不足时显示内联提示）。提供复制、历史与发送操作；发送过的按键命令保存在持久化的按键历史中。
  - **文本输入（Text Input）**：多行文本输入框（含占位提示）、显示器 ID 字段以及全删、历史与发送按钮；发送过的文本保存在文本历史对话框中。
  - **Wm 指令**：屏幕尺寸、屏幕密度、缩放模式与关闭锁屏等命令，支持设置/重置、针对尺寸/密度/缩放的显示器 ID 目标与历史记录。
  - **Settings 读写**：对 `system`、`secure`、`global` 命名空间执行 `settings get`、`put`、`delete` 与 `list` 命令，用户字段可选（留空指向 system 用户 0，支持数字 ID、`current` 与 `cur`），写入与删除需确认。**设备键值**按钮通过 `settings list <namespace>` 读取所选命名空间的全部键值，在可筛选的键值表格中展示并将选中项填入表单。提供执行、复制与历史记录操作。
  - **Content Provider**：`content` 的 query、insert、update、delete、call 命令，可填写 URI、用户、投影、查询条件、排序、方法、参数与带类型的绑定值（增删行使用统一按钮）。
  - **安装（Install）**：通过文件选择器或拖放安装 `.apk`、`.apkm` 与 `.apks` 文件。单个 APK 使用 `adb install`；`.apkm`/`.apks` 归档先解压到临时目录，再通过 `adb install-multiple` 安装并自动清理。提供安装选项（`-r`、`-d`、`-g`、`-t`、`--instant`、`--force-sdk`、`--streaming`）、目标用户与 ABI 字段。可识别 bundletool APK 集（含 `toc.pb`）并提示使用 `bundletool install-apks --apks=<app>.apks` 安装；可识别 `.aab` 文件并明确提示无法直接安装，需先通过 `bundletool build-apks --bundle=<app>.aab --output=<app>.apks` 生成 APK 集，再使用 `bundletool install-apks --apks=<app>.apks` 安装。
  - **操作（Operations）**：加载第三方包列表（`pm list packages -3`）并以可过滤弹窗展示，可针对选中包与目标用户执行启动、强行停止、清除数据、卸载、停用或启用。
  - **文件传输（File Transfer）**：通过文件选择器或拖放将本地文件推送到设备路径，提供常用路径与设备目录树选择器；并提供打开 Device Explorer 的入口，便于从设备拉取文件。
- **设备控制（Device Control）标签页**：
  - **设备开关**：Wi-Fi、移动数据、飞行模式、蓝牙、私网 DNS（含带校验的主机名输入行）、显示点按操作反馈、指针位置、强制 RTL 布局、充电时不休眠、不保留活动与关闭动画，另有日间/夜间/跟随系统三选一的昼夜模式选择（自定义定时与未知状态以当前状态文字显示）。状态从设备读取，切换前需确认，切换后重新读取设备状态。
  - **设备操作**：方向键区（上/左/确定/右/下）、带确认对话框的重启与关机（未选中设备时均禁用，关机采用红色警示按钮样式），以及打开 Running Devices 与 Logcat 工具窗口的底部链接。
  - **设备调试**：获取临时 Root（`adb root`，结果对话框）、设置文件系统可写（`adb remount`）、设备系统信息对话框（支持逐项复制）、生成 Bug 报告（保存到项目的 `bugreports/` 目录）、前台应用的 ART 编译状态、电池状态（`dumpsys battery` 原始输出）、Activity 快照（顶层 Activity、当前焦点、焦点应用与顶层包名）、网络连接诊断（`dumpsys connectivity` 原始输出）与网络流量统计（`dumpsys netstats detail` 原始输出），以及打开 Profiler 工具窗口的底部链接。
- **自定义指令（Custom Commands）标签页**：多行指令输入框，支持 `adb ...` 命令与 ADB Shell 命令，附带可选备注与输入提示；**ADB 帮助**链接会在新的终端标签页中执行 `adb help`。执行会在新的 IDE 终端标签页中运行；保存后持久化到指令列表（上限 100 条，拒绝重复指令），支持逐条执行/删除以及带确认对话框的批量删除。
- **国际化**：
  - 内置英文、简体中文、法语与俄语界面资源。
  - 启动时自动检测系统语言（`zh*`、`fr*`、`ru*` 对应匹配的内置语言，其余语言一律回退英文），也可在设置中手动切换。
  - 支持导入外部语言包：UTF-8 编码的 `.properties` 文件保存在 IDE 配置目录下的 `postADB/languages/<id>.properties`，作为叠加层覆盖内置资源（未翻译的键自动回退英文），无需重新打包插件即可出现在语言选择器中。设置页还可导出当前系统语言（或英文）的模板文件作为翻译起点。
- **输入体验**：输入框占位提示；手动编辑字段的持久化下拉历史（APK 路径、Intent 字段与 extras、包名、Deeplink 字段与 Query 键/值行、Monkey 选项值、连接 IP、Settings 键/值）；各构建器的命令历史（含按键输入历史）；按钮文案因宽度被截断时，悬停显示完整文案；不使用弹窗的内联错误文字统一使用平台错误红色；标签页或设置页初始化失败时提供降级界面。
- **设置**（**Settings/Preferences | Other Settings | PostADB**）：
  - Intent、Deeplink、Monkey、Content、Permission、Input、按键输入、Wm 与 Settings 各模块历史最大条数（1–30，默认 10）；
  - Monkey 默认调试开关（忽略崩溃 / 忽略超时）；
  - 界面语言选择（自动 / English / 简体中文 / Français / Русский / 已导入语言）；
  - 导入语言资源与导出模板操作；
  - 配置备份与恢复：将设置、历史与导入语言包打包为 zip 归档；恢复前会再次确认，并将覆盖当前配置；
  - 设置页底部提供项目主页链接，点击打开 GitHub 仓库。

## 环境要求

- 安装有 Android 插件（`org.jetbrains.android`）与内置 Terminal 插件（`org.jetbrains.plugins.terminal`）的 Android Studio，IntelliJ Platform build 不低于 `253.29346.138`。
- Android SDK platform-tools（`adb`）可通过以下任一方式找到：
  - 项目 `local.properties` 中的 `sdk.dir`；
  - `ANDROID_HOME` 或 `ANDROID_SDK_ROOT` 环境变量；
  - `PATH` 中的 `adb`。
- 至少安装一个 Android SDK Platform，用于 `KEYCODE_*` 补全与离线 AOSP 权限预设（权限预设也可使用缓存或从官方文档获取）。

## 安装

在 **Settings/Preferences | Plugins | Marketplace** 中安装 `PostADB`，或本地构建插件归档（见[从源码构建](#从源码构建)）后通过 **Install Plugin from Disk** 安装。

## 使用

1. 在 Android Studio 右侧打开 **PostADB** 工具窗口。
2. 在顶部选择设备，点击 **Connect by IP** 输入形如 `192.168.1.100:5555` 的地址（失败原因显示在对话框内，成功后自动选中新设备），或点击**断开**经确认后断开选中的 TCP/IP 连接。
3. 选择标签页：
   - **结构化指令**：使用 Intent、权限、Monkey、Deeplink、输入、Wm 指令、Settings 读写、Content Provider、安装、操作与文件传输二级标签页。使用**历史**可回填之前的命令，使用**复制**可将其放入剪贴板。
   - **设备控制**：切换设备开关、选择昼夜模式、使用方向键、重启或关机、运行调试与网络诊断工具，并可通过底部链接打开 Running Devices、Logcat 或 Profiler。
   - **自定义指令**：在 IDE 终端中执行临时命令，保存常用命令以便复用或批量清理。
4. 手动输入的值保存在各字段的下拉历史中，并按各自上限截断。

## 从源码构建

项目使用 Kotlin 2.4.0、Gradle 9.9.4（wrapper 已配置腾讯云镜像）与 IntelliJ Platform Gradle Plugin 2.20.1。插件类使用 Java 21 工具链编译，以匹配最低支持版本 Android Studio 的运行时。

构建环境通过标准 CI 信号区分（`CI=true`，同时识别 GitHub Actions 的 `GITHUB_ACTIONS=true`）：

- **CI 环境**：使用官方仓库与固定的 Gradle 托管 Android Studio `2026.2.3.7`；允许执行兼容性验证、签名与 Marketplace 发布（`verifyPlugin`、`signPlugin`、`verifyPluginSignature`、`publishPlugin`）。
- **位于中国大陆的本地环境**（CN 区域设置或中国大陆时区）：插件与依赖解析使用中国大陆镜像，并必须使用已安装的本地 Android Studio；本地构建不会联网下载 Android Studio，未找到时直接报错并提示配置方式。
- **位于中国大陆以外的本地环境**：使用官方仓库，同样要求使用已安装的本地 Android Studio。

两种本地环境均可执行编译、测试、打包（`buildPlugin`）与 `runIde`，但仅限 CI 的任务——兼容性验证、签名与 Marketplace 发布（`verifyPlugin`、`signPlugin`、`verifyPluginSignature`、`publishPlugin`）——会被拒绝执行。

本地 Android Studio 解析顺序：

1. Gradle 属性 `-PandroidStudioPath=<path>` 或 `-PandroidStudioPaths=<path1>,<path2>`；
2. 环境变量 `ANDROID_STUDIO_HOME`；
3. `local.properties` 中的 `androidStudioPath` / `androidStudioPaths`（已被 Git 忽略）；
4. JetBrains Toolbox 的 `state.json`；
5. 平台默认安装目录。

插件签名仅用于 CI 限定的签名与验签任务；本地开发与 `buildPlugin` 不需要任何签名配置，产物为未签名 ZIP。

CI 上由 **Release** 工作流从仓库 secrets `PRIVATE_KEY` 与 `CERTIFICATE_CHAIN` 注入私钥和证书链（PEM 内容通过环境变量传给 Gradle）；`local.properties` 已被 Git 忽略，CI 不会读取。

如果确实需要在本地执行 `signPlugin` 或 `verifyPluginSignature`，必须先解除 CI 限制：使用 `CI=true`（或 `GITHUB_ACTIONS=true`）运行——这会同时切换到 CI 构建路径（官方仓库，并使用按需联网下载的 Gradle 托管 Android Studio `2026.2.3.7`，而非本地已安装的 IDE）——或者自行修改 `build.gradle.kts` 移除 `ciOnlyTaskNames` 限制。然后按以下优先级（从高到低）提供密钥路径：

1. `local.properties`（已被 Git 忽略）：

   ```properties
   signing.privateKeyFile=<private.pem 的绝对路径>
   signing.certificateChainFile=<chain.crt 的绝对路径>
   ```

2. Gradle 属性 `-Psigning.privateKeyFile=<path>` 与 `-Psigning.certificateChainFile=<path>`；
3. 环境变量 `SIGNING_PRIVATE_KEY_FILE` 与 `SIGNING_CERTIFICATE_CHAIN_FILE`。

两项均解析到后，`signPlugin` 会为构建产物生成带 `-signed.zip` 后缀的签名包，`verifyPluginSignature` 用于验证该签名。`build.gradle.kts` 已声明 `zipSigner("0.1.45")` 依赖，无需再配置 `signing.cliPath`。

本地开发与打包（使用已安装的本地 Android Studio）：

```bash
./gradlew compileKotlin          # 编译插件
./gradlew compileTestKotlin      # 编译单元测试
./gradlew test                   # 运行单元测试
./gradlew buildPlugin            # 在 build/output 生成未签名插件 ZIP
./gradlew runIde                 # 启动带插件的沙箱 Android Studio
```

仅限 CI（本地调用兼容性验证、签名与 Marketplace 发布会直接失败）：

```bash
./gradlew verifyPlugin           # 针对 IDE 构建验证插件兼容性
./gradlew signPlugin             # 配置签名密钥后为插件 ZIP 签名
./gradlew verifyPluginSignature  # 验证已签名的插件 ZIP
./gradlew publishPlugin          # 将已签名插件发布到 JetBrains Marketplace（需要 PUBLISH_TOKEN）
```

兼容性验证、签名与 Marketplace 发布（`verifyPlugin`、`signPlugin`、`verifyPluginSignature`、`publishPlugin`）仅限 CI 环境（`CI=true` 或 `GITHUB_ACTIONS=true`），由 CI 工作流（如 `.github/workflows`）执行；如果确实需要在本地执行，请自行配置好所需环境并修改 `build.gradle.kts`。`.run/` 中同样提供了预置运行配置。

打标签发布前需先从 `[Unreleased]` 变更日志与 `README.md` 中带标记的 `plugin-description` 段落生成发布元数据：

```bash
./gradlew updateChangelog updatePluginXmlChangeNotes updatePluginXmlDescription -PpluginVersion=<version>
```

`updateChangelog` 将 `CHANGELOG.md` 与 `CHANGELOG.zh-CN.md` 中的 `[Unreleased]` 提升为 `## [<version>] - <date>` 并在顶部补入新的空 `[Unreleased]` 段落；`updatePluginXmlChangeNotes` 将对应的英文变更日志写入 `src/main/resources/META-INF/plugin.xml` 的 `<change-notes>`；`updatePluginXmlDescription` 将 `README.md` 的 `plugin-description` 段落渲染为 `plugin.xml` 的 `<description>`。`patchPluginXml` 会把同一份描述与当前发布版本的变更日志应用到打包产物中的 `plugin.xml`。**Prepare Release** 工作流会执行这三个任务，并运行编译、测试、`verifyPlugin` 与 `buildPlugin` 验证，随后把元数据提交到 `develop` 并自动合并 `develop` → `master` 的 PR。**Release** 工作流由 `v*` 标签或手动输入的版本触发，解析发布版本号并校验两份变更日志都包含该版本段落且 `plugin.xml` 含 `<change-notes>`，之后构建、签名、发布 GitHub Release 并上传至 JetBrains Marketplace。

## 项目结构

```text
.
├── core/                         消息资源、模型、常量与设置（被所有模块依赖）
│   └── src/main/kotlin
│       ├── MyMessageBundle.kt        内置与导入资源包的语言解析
│       └── com/gitalive
│           ├── ExternalLanguageRegistry.kt  导入语言包与模板导出
│           ├── PluginConstants.kt           插件显示名称常量
│           ├── model/                   设备、按键事件、键码与自定义指令模型
│           └── settings/                持久化设置（AdbToolsSettings）
├── domain/                       纯命令编解码、分词器、分包解压、设备开关与调试试解、
│   └── src/main/kotlin           系统信息报告、Shell 命令模板
│       └── com/gitalive/domain/
├── adb/                          ADB 服务与进程执行器、设备管理、SDK 定位、键码与 AOSP
│   └── src/main/kotlin           权限目录、历史状态、终端启动器、AdbCriticalSection、
│       └── com/gitalive/services/ AdbConflictDetector、AdbResourceConflictMonitor
├── ui/                           Swing 视图、区块构建、对话框与 Presenter（MVP）
│   └── src/main/kotlin/com/gitalive/ui/
│       ├── view/                 被动视图接口
│       ├── presenter/            基于协程的 Presenter（MVP）
│       ├── ButtonEffects.kt      按钮样式与溢出悬停提示
│       ├── HistoryFields.kt      带持久化下拉历史的输入框
│       ├── *Panel.kt             Swing 视图、区块构建与对话框
│       └── *Sections.kt          结构化指令与设备控制区块构建
├── src/main/kotlin
│   └── com/gitalive
│       ├── AdbToolWindowFactory.kt   工具窗口注册、降级与刷新
│       └── settings/                 设置页（AdbToolsConfigurable）与配置备份
├── src/main/resources
│   ├── META-INF/plugin.xml       插件配置
│   ├── icons/                    工具窗口与操作图标
│   └── messages/                 界面资源：英文（基准）、zh、fr、ru
├── */src/test/kotlin             各模块单元测试：编解码、Presenter、并发、国际化、
│                                 设置加载与配置备份
├── build.gradle.kts              构建、签名与依赖配置（根插件模块）
├── gradle/libs.versions.toml     版本目录
├── gradle.properties             Gradle 属性
├── settings.gradle.kts           仓库、插件管理与模块包含配置
└── .github/workflows/            CI 工作流：build（校验、测试、打包）、prepare-release（提升变更日志与 plugin.xml change-notes 并合并到 master）与 release（签名、发布）
```

模块依赖为单向分层：`:core` ← `:domain` ← `:adb` ← `:ui` ← 根插件模块（根模块通过 `pluginComposedModule` 把子模块类合并进主插件 JAR）。

## 架构说明

- 项目按单向依赖拆分为分层 Gradle 模块：`:core` ← `:domain` ← `:adb` ← `:ui` ← 根插件模块。子模块通过 `pluginComposedModule` 合并进主插件 JAR；根模块只保留工具窗口工厂、设置页与配置备份。
- 界面采用被动 MVP 结构：面板实现视图接口，Presenter 协调服务并通过协程更新状态，领域层存放纯命令编码、解码、分词、解析与转义逻辑。
- ADB 属于临界资源，由应用级共享的 `AdbCriticalSection` 统一协调：所有 adb 调用（用户操作、设备轮询、开关刷新、目录列表与 IP 连接）通过同一个 `withAdb` 互斥锁串行执行，多个 IDE 项目窗口共享该锁，嵌套 `withAdb` 调用通过协程锁令牌重入而不会死锁。同一时间只允许一个用户触发的操作占用用户操作槽：任何标签页中再次点击按钮或按键会立即以忙碌弹窗拒绝，不再排队；后台 adb 任务不会拒绝用户操作（生成 Bug 报告期间显示进行中状态）。停止 Monkey 会先取消正在运行的 Monkey 命令再执行 `killall monkey`；取消待处理任务（例如关闭工具窗口）会终止其正在运行的 adb 进程并抑制过期输出。
- 插件之外的资源占用由应用级 `AdbResourceConflictMonitor` 统一检测（在 IDE 内所有已打开项目间共享）：adb 调用失败或超时后，经防抖探测 5037 端口的监听进程（Windows 下使用 `netstat`/`tasklist`）以及长驻的外部 adb 客户端（Windows 下使用 PowerShell CIM，其他系统使用 `ps`）。5037 端口被非 adb 进程监听、服务端版本不匹配、守护进程启动失败或存在长驻外部 adb 客户端时，设备栏上方会显示提示横幅；端口被占用与外部客户端两种情况另提供“复制 PID / 复制命令”操作（已知 PID 时）。插件只做提示，不主动结束进程或重启 adb 服务端。之后若 adb 调用成功，横幅会在短暂延迟后自动消失。
- 设备开关、昼夜模式切换与设备变更刷新共享同一互斥锁，避免快速切换交错执行应用/刷新流程；开关、昼夜模式、重启与关机确认框显示目标设备名，确认后会重新校验选中设备，开关在确认后立即置忙，每次切换后都会重新读取完整设备状态（全部开关通过一条带分段标记的 adb shell 命令读取，组合读取失败时保留上一次快照）。
- Settings 标签页在调用 adb 前校验用户字段（数字 ID、`current` 或 `cur`），对含 shell 特殊字符的值加引号转义，写入与删除前确认，并将 `settings list` 的键值结果展示在可筛选表格中，选中后可回填表单。
- Presenter 状态与界面更新运行在 IDE 事件分发线程（EDT）上；后台任务完成后回到该线程再更新视图或持久化设置。
- 外部 ADB 进程在协程中运行，具备输出并发排空、1,048,576 字符输出上限与强制超时，失败信息展示在界面中而不会阻塞 IDE。adb 可执行文件路径按项目解析一次（local.properties、ANDROID_HOME / ANDROID_SDK_ROOT、PATH）后缓存，由 ADB 服务、设备管理与自定义指令终端共用。
- 自定义指令通过 IDE 终端执行；配置备份生成带版本标记的 zip 包（含设置、历史与导入语言包），恢复前会校验格式。
- 界面文案经由插件自管理的 `ResourceBundle` 读取，导入的语言包叠加在内置资源之上，因此新增语言无需修改代码或重新发版。

## 仓库

源码与问题跟踪：<https://github.com/Git-a-Live/PostADB>

## 许可证

基于 Apache License 2.0 授权。详见 [LICENSE](LICENSE) 与 [NOTICE](NOTICE)。
