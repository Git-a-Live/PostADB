# ADBToolsWithGUI 更新日志

[![English](https://img.shields.io/badge/CHANGELOG-English-lightgrey.svg)](CHANGELOG.md) [![简体中文](https://img.shields.io/badge/CHANGELOG-%E7%AE%80%E4%BD%93%E4%B8%AD%E6%96%87-blue.svg)](#)

本项目的重要变更均记录在此文件中。

格式遵循 [Keep a Changelog](https://keepachangelog.com/zh-CN/1.1.0/)。

## [未发布]

### 新增

- 内置英文、简体中文、法语与俄语界面资源，启动时自动检测系统语言（不支持的语言回退英文），并在设置中提供手动语言选择。
- 外部语言包导入：存放在 IDE 配置目录（`adbToolsWithGUI/languages/`）下的 UTF-8 `.properties` 文件可叠加覆盖内置资源，无需重新构建插件即可出现在语言选择器中。
- 设置页导出语言模板，生成当前系统语言（或英文）的 UTF-8 配置文件作为翻译起点。
- 支持分包 APK 归档安装：`.apkm` 与 `.apks` 文件解压到临时目录后通过 `adb install-multiple -r` 安装；识别 bundletool APK 集与 `.aab` 包并给出可操作的提示。
- 设备标签页自定义命令控制台：多行可滚动输入框，接受 Shell 命令或完整 `adb` 命令（支持引号感知的分词），输入时从命令历史与已保存命令中自动补全，持久化命令历史，并支持已保存命令按钮与删除操作。
- 按钮溢出悬停提示：仅当按钮文案因宽度被截断时，悬停显示完整文案。

### 变更

- 结构化 Deeplink 构建器从设备标签页迁移至遥控标签页；设备标签页改为承载自定义命令控制台。
- Shell 命令输入框与自定义命令区块合并为单一的自定义命令区块，并内置输出控制台。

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
