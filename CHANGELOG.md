# ADBToolsWithGUI Changelog

All notable changes to this project are documented in this file.

The format is based on [Keep a Changelog](https://keepachangelog.com/en/1.1.0/).

## [Unreleased]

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
