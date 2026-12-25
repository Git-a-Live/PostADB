# ADBToolsWithGUI Changelog

[![English](https://img.shields.io/badge/CHANGELOG-English-lightgrey.svg)](#) [![简体中文](https://img.shields.io/badge/CHANGELOG-%E7%AE%80%E4%BD%93%E4%B8%AD%E6%96%87-blue.svg)](CHANGELOG.zh-CN.md)

All notable changes to this project are documented in this file.

The format is based on [Keep a Changelog](https://keepachangelog.com/en/1.1.0/).

## [Unreleased]

### Removed

- The Custom Commands tab, its presenter, view, settings (`customCommands`,
  `customCommandHistory`) and related string resources; use the IDE Terminal for free-form ADB
  commands.

## [1.2026.1225] - 2026-12-25

### Added

- Built-in English, Simplified Chinese, French and Russian UI resources with automatic system
  language detection (unsupported languages fall back to English) and a manual language selector in
  settings.
- External language pack import: UTF-8 `.properties` files stored under the IDE configuration
  directory (`adbToolsWithGUI/languages/`) overlay the built-in bundle and appear in the language
  selector without rebuilding the plugin. Imported templates are validated with `MessageFormat`
  before being saved.
- Language template export from settings, producing a UTF-8 configuration file for the current
  system language (or English) to use as a starting point for translations.
- Installation support for split APK archives: `.apkm` and `.apks` files are unpacked to a
  temporary directory and installed with `adb install-multiple -r`; bundletool APK sets and `.aab`
  bundles are detected and reported with actionable guidance.
- **Commands** tab: a Custom Commands console (multi-line scrollable input accepting shell commands
  or full `adb` commands with quote-aware tokenization, live completion from command history and
  saved commands, persisted history, saved command buttons with delete actions), a structured
  deeplink builder and a structured Monkey stress-test builder (package, event count, seed,
  throttle, verbosity, ignore-crashes/ignore-timeouts flags, extra options and Stop/Copy/History).
- Device tab file transfer: push local files (file chooser or drag and drop) to a device path with
  a device directory tree picker and a device explorer launcher.
- Device tab quick actions for temporary root (`adb root`) and making the filesystem writable
  (`adb remount`), plus status feedback for quick commands.
- Settings for Monkey default debug flags (ignore crashes / ignore timeouts) and Monkey history
  limit; the Monkey panel reflects the configured defaults.
- Button overflow tooltips: the full label is shown on hover only when the button text is clipped by
  its width.
- D-pad and system key buttons, manual key event input with KEYCODE completion loaded from the
  installed Android SDK, and text input with persisted history on the Device tab.

### Changed

- The Remote tab was renamed to **Commands** and is ordered Application, Commands, Device; the
  Commands tab hosts deeplink, Monkey and custom command sections in that order.
- Key events and text input moved from the Remote tab to the Device tab.
- Split APK installation, package actions and Intent sending are available on the Application tab
  with the same workflows as before.
- Device quick commands and other ADB operations now report failure output (non-zero exit codes,
  timeouts, `Failure [` uninstall results) instead of succeeding silently.
- Long-running operations use dedicated timeouts (install/push 300 s, Monkey 600 s).

### Fixed

- Plugin classes are compiled for Java 21 so the plugin loads on the minimum supported Android
  Studio 2025.3 (JBR 21) instead of failing with `UnsupportedClassVersionError`.
- Captured ADB process output is capped at 1 MiB with a truncation notice to prevent unbounded
  memory growth from commands such as `adb shell logcat`.
- Cancelling or timing out an ADB operation kills the process tree and closes the reader stream so
  the serialized ADB queue cannot stall.
- `CancellationException` is propagated instead of being converted into `ERROR:` output.
- Tooltips use standard Swing HTML instead of the 262-only `com.intellij.ide.setToolTipText`
  extension so the plugin compiles and verifies on Android Studio 253.
- An empty KEYCODE catalog (no Android SDK platform installed yet) is no longer cached, so
  completion recovers once the SDK becomes available.
- Tool window refresh and settings page creation/apply are guarded against exceptions with logging.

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
