# ADBToolsWithGUI Changelog

[![English](https://img.shields.io/badge/CHANGELOG-English-lightgrey.svg)](#) [![简体中文](https://img.shields.io/badge/CHANGELOG-%E7%AE%80%E4%BD%93%E4%B8%AD%E6%96%87-blue.svg)](CHANGELOG.zh-CN.md)

All notable changes to this project are documented in this file.

The format is based on [Keep a Changelog](https://keepachangelog.com/en/1.1.0/).

## [Unreleased]

### Added

- Built-in English, Simplified Chinese, French and Russian UI resources with automatic system
  language detection (unsupported languages fall back to English) and a manual language selector in
  settings.
- External language pack import: UTF-8 `.properties` files stored under the IDE configuration
  directory (`adbToolsWithGUI/languages/`) overlay the built-in bundle and appear in the language
  selector without rebuilding the plugin.
- Language template export from settings, producing a UTF-8 configuration file for the current
  system language (or English) to use as a starting point for translations.
- Installation support for split APK archives: `.apkm` and `.apks` files are unpacked to a
  temporary directory and installed with `adb install-multiple -r`; bundletool APK sets and `.aab`
  bundles are detected and reported with actionable guidance.
- Device tab custom commands console: multi-line scrollable input accepting shell commands or full
  `adb` commands (with quote-aware tokenization), live completion from command history and saved
  commands while typing, persisted command history, and saved command buttons with delete actions.
- Button overflow tooltips: the full label is shown on hover only when the button text is clipped by
  its width.

### Changed

- The structured deeplink builder moved from the Device tab to the Remote tab; the Device tab now
  hosts the Custom Commands console.
- The shell command field and custom command section were merged into a single Custom Commands
  section with the output console.

## [1.2026.1224] - 2026-12-24

Initial release.

### Added

- Visual ADBToolsWithGUI tool window in Android Studio with a device selector bar, automatic device polling refresh, and Connect by IP for wireless debugging.
- Remote tab with D-pad and system key buttons, manual key event input with KEYCODE completion loaded from the installed Android SDK, and text sending with persisted history.
- Manual key input accepts completion labels, full or short KEYCODE names, and numeric key codes, resolving them to key values before sending.
- Device tab with quick commands for screen, rotation, day/night mode, Wi-Fi, mobile data, layout bounds, and reboot; a structured deeplink builder with history and copy actions; and a shell command console with output display.
- Application tab with APK installation through a file chooser or drag and drop, third-party package listing, package actions (Start, Force Stop, Wipe Data, Uninstall), and a generic Intent sender for broadcast, start activity, start service, and start foreground service with typed extras.
- Copy, Send, and History actions for Intent commands, with compatibility for previously saved broadcast history.
- Persistent dropdown history for manually edited inputs, including APK paths, Intent fields and extras, package names, deeplink fields, shell commands, and connect IP addresses.
- Settings page under Other Settings for configuring the maximum number of Intent and deeplink history records.
- Input hints for text fields and graceful fallback UI when the tool window fails to initialize.
- Serialized coroutine-based ADB command execution with process output draining, timeouts, and failure containment.
