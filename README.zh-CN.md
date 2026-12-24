# ADBToolsWithGUI

[![English](https://img.shields.io/badge/README-English-lightgrey.svg)](README.md) [![简体中文](https://img.shields.io/badge/README-%E7%AE%80%E4%BD%93%E4%B8%AD%E6%96%87-blue.svg)](#)

ADBToolsWithGUI 为 Android Studio 提供可视化的 ADB 控制面板。无需离开 IDE 或在终端中手动输入命令，即可控制已连接的设备与模拟器、发送 Intent 与按键事件、构建并启动 Deeplink、执行 Shell 或完整 `adb` 命令并保存自定义命令，以及管理已安装应用。

## 功能

- **设备选择栏**：列出当前可见的 ADB 设备，随设备轮询保持当前选择同步，并支持通过 **Connect by IP** 进行无线调试连接。
- **命令（Commands）标签页**：
  - 结构化 Deeplink 构建器（Action、Scheme、Host、Path、Query），支持启动、复制与历史记录。
  - 结构化 Monkey 压测构建器（包名、事件数、随机种子、事件间隔、详细级别、忽略崩溃/超时开关与附加选项），支持运行、停止、复制与历史记录。
  - **自定义命令（Custom Commands）**控制台：多行可滚动输入框，既接受普通 Shell 命令（`dumpsys battery`），也接受完整 adb 命令（`adb install -r "C:/builds/app x.apk"`、`adb push`、`adb shell ...`）。输入时自动匹配命令历史与已保存命令作为补全项。**保存**将命令固定为按钮，**历史**打开持久化的命令历史，**运行**在当前选中设备上执行并在控制台区域输出结果。已保存命令以可点击按钮展示，并提供删除控件。
- **设备（Device）标签页**：
  - 快捷命令：熄屏、唤醒、顺时针/逆时针旋转、日间/夜间模式、Wi-Fi 与移动数据开关、布局边界显示、重启、获取临时 Root 与设置文件系统可写。
  - 方向键与系统按键（返回、主页、菜单、音量-、删除、音量+）。
  - 手动按键输入框，支持基于已安装 Android SDK 的 `KEYCODE_*` 常量补全。选中补全项会替换输入框内容；输入支持补全标签（`KEYCODE_BACK (4)`）、完整名称（`KEYCODE_BACK`）、简称（`BACK`）或数字键码（`4`）。
  - 文本输入与发送，带持久化历史下拉。
- **应用（Application）标签页**：
  - 通过文件选择器或拖放安装 `.apk`、`.apkm` 与 `.apks` 文件。单个 APK 使用 `adb install -r`；`.apkm`/`.apks` 归档先解压到临时目录，再通过 `adb install-multiple -r` 安装，随后自动清理。可识别 bundletool APK 集（含 `toc.pb`）并提示使用 `bundletool install-apks` 安装。可识别 `.aab` 文件并明确提示无法直接安装，需先转换为 APK 集。
  - 第三方包列表（`pm list packages -3`）与包操作：启动、强行停止、清除数据与卸载。
  - Intent 发送器，支持 `am broadcast`、`am start`、`am startservice` 与 `am start-foreground-service`，可填写 Action、Data、MIME Type、Category、Component、Package、Flags 与 Options，并动态添加带类型的 extras（`--es`、`--esn`、`--ez`、`--ei`、`--el`、`--ef`、`--ed`、`--eu`、`--ecn`、`--eia`、`--ela`、`--efa`、`--esa`）。
  - 生成命令的发送、复制与历史记录操作。
- **国际化**：
  - 内置英文、简体中文、法语与俄语界面资源。
  - 启动时自动检测系统语言（`zh*`、`fr*`、`ru*` 对应匹配的内置语言，其余语言一律回退英文），也可在设置中手动切换。
  - 支持导入外部语言包：UTF-8 编码的 `.properties` 文件保存在 IDE 配置目录下的 `adbToolsWithGUI/languages/<id>.properties`，作为叠加层覆盖内置资源（未翻译的键自动回退英文），无需重新打包插件即可出现在语言选择器中。设置页还可导出当前系统语言（或英文）的模板文件作为翻译起点。
- **输入体验**：输入框占位提示；手动编辑字段的持久化下拉历史（APK 路径、Intent 字段与 extras、包名、Deeplink 字段、连接 IP）；按钮文案因宽度被截断时，悬停显示完整文案；工具窗口某区块初始化失败时提供降级界面。
- **设置**（**Settings/Preferences | Other Settings | ADBToolsWithGUI**）：
  - Intent 与 Deeplink 历史最大条数（1–30，默认 10）；
  - 界面语言选择（自动 / English / 简体中文 / Français / Русский / 已导入语言）；
  - 导入语言资源与导出模板操作。

## 环境要求

- 安装有 Android 插件的 Android Studio（`org.jetbrains.android`），IntelliJ Platform build 不低于 `253.29346.138`。
- Android SDK platform-tools（`adb`）可通过以下任一方式找到：
  - 项目 `local.properties` 中的 `sdk.dir`；
  - `ANDROID_HOME` 或 `ANDROID_SDK_ROOT` 环境变量；
  - `PATH` 中的 `adb`。
- 至少安装一个 Android SDK Platform 以支持 `KEYCODE_*` 补全。

## 安装

在 **Settings/Preferences | Plugins | Marketplace** 中安装 `ADBToolsWithGUI`，或本地构建插件归档（见[从源码构建](#从源码构建)）后通过 **Install Plugin from Disk** 安装。

## 使用

1. 在 Android Studio 右侧打开 **ADB Tools** 工具窗口。
2. 在顶部选择设备，或点击 **Connect by IP** 输入形如 `192.168.1.100:5555` 的地址。
3. 选择标签页：
   - **应用（Application）**：安装 APK/APKM/APKS、加载包列表、执行包操作，或编写并发送 Intent。使用**历史**可回填之前的命令，使用**复制**可将其放入剪贴板。
   - **命令（Commands）**：在**自定义命令**中输入 Shell 或完整 adb 命令，保存复用、查看历史，并在控制台区域查看输出；构建并启动 Deeplink；构建并运行 Monkey 压测。
   - **设备（Device）**：运行快捷命令、点击按键按钮、发送文本或传输文件。
4. 手动输入的值保存在各字段的下拉历史中，并按各自上限截断。

## 从源码构建

项目使用 Kotlin 2.4、Gradle 9.9.4（wrapper 已配置腾讯云镜像）与 IntelliJ Platform Gradle Plugin 2.20.1。找到本地 Android Studio 时以本地安装为编译目标，否则 Gradle 会下载 Android Studio `2026.2.3.7`。

本地 Android Studio 解析顺序：

1. Gradle 属性 `-PandroidStudioPath=<path>`；
2. 环境变量 `ANDROID_STUDIO_HOME`；
3. `local.properties` 中的 `androidStudioPath`（已被 Git 忽略）；
4. JetBrains Toolbox 的 `state.json`；
5. 平台默认安装目录。

插件签名是可选的，通过 `local.properties`（已被 Git 忽略）配置：

```properties
signing.privateKeyFile=<private.pem 的绝对路径>
signing.certificateChainFile=<chain.crt 的绝对路径>
```

两者均配置后，`signPlugin` 会为构建产物签名，`verifyPluginSignature` 可验证签名。

常用命令：

```bash
./gradlew compileKotlin          # 编译插件
./gradlew test                   # 运行单元测试
./gradlew runIde                 # 启动带插件的沙箱 Android Studio
./gradlew verifyPlugin           # 验证插件兼容性
./gradlew buildPlugin            # 在 build/output 生成插件 ZIP
./gradlew signPlugin             # 配置签名密钥后为插件 ZIP 签名
```

`.run/` 中同样提供了预置运行配置。

## 项目结构

```text
.
├── src/main/kotlin
│   ├── MyMessageBundle.kt       内置与导入资源包的语言解析
│   ├── ExternalLanguageRegistry.kt  导入语言包与模板导出
│   └── com/gitalive
│       ├── AdbToolWindowFactory.kt   工具窗口注册、降级与刷新
│       ├── model/                设备、按键事件与键码模型
│       ├── domain/               命令编解码、分词器、分包解压、Shell 命令模板
│       ├── services/             ADB 服务、设备管理、SDK 定位、键码目录、历史状态
│       ├── settings/             持久化设置与设置页
│       └── ui/
│           ├── view/             被动视图接口
│           ├── presenter/        基于协程的 Presenter（MVP）
│           ├── ButtonEffects.kt  按钮样式与溢出悬停提示
│           ├── HistoryFields.kt  带持久化下拉历史的输入框
│           └── *Panel.kt         Swing 视图与对话框
├── src/main/resources
│   ├── META-INF/plugin.xml       插件配置
│   ├── icons/                    工具窗口图标
│   └── messages/                 界面资源：英文（基准）、zh、fr、ru
├── src/test/kotlin               编解码、Presenter、并发、国际化与状态加载单元测试
├── build.gradle.kts              构建、签名与依赖配置
├── gradle.properties             Gradle 属性
└── settings.gradle.kts           仓库与插件管理配置
```

## 架构说明

- 界面采用被动 MVP 结构：面板实现视图接口，Presenter 协调服务并通过协程更新状态，领域层存放纯命令编码、解码、分词与转义逻辑。
- 同一工具窗口内的所有 ADB 操作通过单并发许可的协程调度器串行执行，保证快速操作按提交顺序执行且状态更新一致。新命令会取消上一条命令；取消会终止正在运行的进程并抑制其过期输出。
- Presenter 状态与界面更新运行在 IDE 事件分发线程（EDT）上；后台任务完成后回到该线程再更新视图或持久化设置。
- 外部 ADB 进程在协程中运行，具备输出并发排空与强制超时，失败信息展示在界面中而不会阻塞 IDE。
- 界面文案经由插件自管理的 `ResourceBundle` 读取，导入的语言包叠加在内置资源之上，因此新增语言无需修改代码或重新发版。

## 仓库

源码与问题跟踪：<https://github.com/Git-a-Live/ADBToolsWithGUI>

## 许可证

基于 Apache License 2.0 授权。详见 [LICENSE](LICENSE) 与 [NOTICE](NOTICE)。
