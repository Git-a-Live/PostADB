# PostADB Changelog

[![English](https://img.shields.io/badge/CHANGELOG-English-lightgrey.svg)](#) [![简体中文](https://img.shields.io/badge/CHANGELOG-%E7%AE%80%E4%BD%93%E4%B8%AD%E6%96%87-blue.svg)](CHANGELOG.zh-CN.md)

All notable changes to this project are documented in this file.

The format is based on [Keep a Changelog](https://keepachangelog.com/en/1.1.0/).

## [Unreleased]

## [2.2026.1230] - 2026-12-30

### Added

- Device selection bar: a **Disconnect** action for the selected TCP/IP device (`host:port`) with
  a confirmation dialog; the button is disabled for USB and emulator serials, while a disconnect
  is in flight or when no device is selected, runs `adb disconnect` and reports failures in an
  error dialog.
- Connect by IP dialog: connection feedback is shown inline under the IP field (failure reason or
  a connected-but-unavailable message); a successful connection refreshes the device list,
  selects the new device and closes the dialog.
- Structured Monkey options: 34 AOSP `monkey` flags as option rows with localized descriptions
  and a value field, boolean switches that disable the value field, custom flag support and
  add/remove row buttons.
- Deeplink query parameters as key/value rows with add/remove buttons, and an Extra options
  field (`-p`, `-n`, `-f`, `-W`, ...) appended after the `-d` URI; Go runs the complete
  `am start` command including `--display` and the extra options.
- Key Input: a Single key / Key combination mode selector. Combination mode sends
  `input [-d] keycombination [-t <ms>] <key> <key>...`, hides keyevent-only options, reuses the
  hold-duration field as `-t`, completes `KEYCODE_*` names token by token and blocks fewer than
  two key codes with an inline hint. Copy and History actions with persisted key command history
  and a configurable limit (1-30, default 10).
- Text Input: a multi-line text area with placeholder, a sent-text history dialog and Clear all
  and Send actions.
- Custom Commands: an **ADB Help** link that opens a terminal tab running `adb help`.

### Changed

- The Gesture Input block contains gestures only (tap, swipe, drag and drop, roll, motion event);
  key events and text input live in the dedicated Key Input and Text Input blocks.
- Intent extra rows, deeplink query rows, Monkey option rows and Content bind rows share unified
  square add/remove buttons.
- Reboot and Shut Down are disabled while no device is selected; Shut Down uses the destructive
  red button style.
- The Settings history limit list includes Key Input records.

### Fixed

- Key combination completion splits the active key token on any whitespace (including tabs) and
  filters by the token before the caret.
- Non-popup error text uses the platform error color in the key input hint label and in settings
  export/import/backup/restore status labels.

## [2.2026.1229] - 2026-12-29

### Added

- External ADB conflict reporting: a non-adb listener on port 5037, a server version mismatch, a
  daemon start failure or a long-running external `adb` client is surfaced as an in-panel banner
  above the device bar with Copy PID / Copy Command actions; the banner clears after a short delay
  once a later adb call succeeds. The plugin only reports and never kills processes or restarts
  the adb server.
- Settings read/write tab: structured `settings get`/`put`/`delete`/`list` commands for the
  `system`, `secure` and `global` namespaces with an optional user field (blank targets system user
  0; numeric IDs, `current` and `cur` are accepted), confirmation before `put`/`delete`, persisted
  history with a configurable limit, and a **Device keys** dialog that reads
  `settings list <namespace>` into a filterable key/value table and fills the selected entry into
  the form.
- Device Control additions: a Day/Night/Auto day/night mode selector (custom schedules and unknown
  states are shown as a current-state label), Don't Keep Activities and Disable Animations
  developer switches, Connectivity Diagnostics (`dumpsys connectivity`) and Network Stats
  (`dumpsys netstats detail`) debug actions, and Logcat and Profiler jump links. The Stay Awake
  switch is labelled Stay Awake While Charging.
- Release tooling: `updateChangelog`, `updatePluginXmlChangeNotes` and
  `updatePluginXmlDescription` Gradle tasks and a Prepare Release workflow that promotes
  `[Unreleased]` entries, updates `plugin.xml` change notes and the description from README.md,
  verifies the build, commits to `develop` and merges to `master`; the Release workflow derives
  the version from the tag and verifies prepared release metadata before building.

### Changed

- ADB coordination is application-scoped: all IDE project windows now share one adb mutex and one
  user-action slot instead of per-project coordination.
- AOSP permission presets now query only the global Android developer documentation outside
  mainland China; in a confirmed mainland China environment the global site and the China mirror
  are queried in parallel and the first successful response cancels the other request, with a
  near-simultaneous tie preferring the global site.

### Fixed

- The bundletool guidance for `.aab` and `.apks` files now shows complete commands with the
  required arguments: `bundletool build-apks --bundle=<app>.aab --output=<app>.apks` followed by
  `bundletool install-apks --apks=<app>.apks`.
- Removed invalid command options: the `--grant-all-runtime-permissions` install toggle (`-g`
  already grants all runtime permissions), the `wm overscan` Wm type (removed from Android 11) and
  the `wm immersive` Wm type (not an AOSP `wm` subcommand).
- Settings values are quoted with a safe-token allowlist that also escapes backticks, empty `put`
  values are accepted, invalid user IDs are rejected before any adb call, and `settings` error
  output is classified separately so list keys such as `failure_*` are not treated as errors.
- Day/night mode distinguishes custom schedules and unknown states from Auto and allows selecting
  Auto from a custom schedule.
- Device switches and day/night mode are read in one marked adb shell command; when the combined
  read fails the previous snapshot is kept.

## [2.2026.1227] - 2026-12-27

### Added

- Android robot with a USB cable plugin logo (`pluginIcon.svg`, `pluginIcon_dark.svg`).

### Changed

- The module-split changes first ship in `2.2026.1227`.

### Fixed

- Use `java.awt.Insets` instead of the internal `JBInsets.emptyInsets()` so `verifyPlugin` no longer fails on internal API usages.

## [2.2026.1226] - 2026-12-26

### Added

- Structured Content Provider builder (`content` query, insert, update, delete and call) and
  structured Permission builder (`pm grant`/`pm revoke`) with a filterable AOSP permission preset
  list loaded from the highest installed Android SDK, a cache, or the official Android developer
  documentation (China mirror preferred in mainland China).
- Structured Input gesture builder (tap, swipe, drag and drop, roll, motion event, key event, key
  combination, text) with source, coordinates, duration, key, text, options and display ID fields.
- Structured Wm builder (display size, density, overscan, scaling, immersive mode and dismiss
  keyguard) with Set/Reset actions and display ID targeting for size, density and scaling.
- Display ID targeting for key events, text input, Input, Intent and Deeplink commands; key event
  options (`--longpress`, `--doubletap`, `--async`) with delay and hold-duration fields and a
  conflict hint.
- Install option toggles (`-r`, `-d`, `-g`, `-t`, `--grant-all-runtime-permissions`, `--instant`,
  `--force-sdk`, `--streaming`), target user and ABI fields for APK/APKM/APKS installation; the
  package list is shown in a filterable popup and the operation selector includes Disable/Enable
  with a target user field.
- Device Control tab: device switches for Wi-Fi, Mobile Data, Airplane Mode, Bluetooth, Private DNS
  (with a validated hostname row), Show Taps, Pointer Location, Force RTL and Stay Awake, read from
  the device and confirmed before applying; D-pad cluster; Reboot and Shut Down confirmations;
  Running Devices link; debug tools for Temporary Root, Make Filesystem Writable, Device System Info
  (with per-item copy), Generate Bug Report (saved under the project's `bugreports/` directory),
  ART Compile State, Battery State and Activity Snapshot.
- Custom Commands tab: multi-line command input with hint, optional remark, execution in a new IDE
  terminal tab, persisted command list (limit 100, duplicates rejected) with per-item Run/Delete
  and confirmed batch deletion.
- Per-module history limits for Content, Permission, Input, Wm and Monkey in addition to Intent and
  Deeplink; configuration backup/restore as a zip archive covering settings, histories and imported
  language packs, with overwrite confirmation before restore.
- Plugin and tool window display name renamed from ADBToolsWithGUI to PostADB.
- Project homepage link at the bottom of the settings page that opens the GitHub repository.

### Changed

- Command-related UI was consolidated into the **Structured Commands** tab with secondary tabs in
  the order Intent, Permissions, Monkey, Deeplink, Input (gestures, key events, text), Wm, Content
  Provider, Install, Operations and File Transfer; the former Application, Remote and Common
  Operations primary tabs were removed.
- Tab order is Structured Commands, Device Control, Custom Commands.
- Device switches require confirmation and are re-read from the device after each change; a
  cancelled toggle leaves the switch at the device state.
- Structured commands report results through a unified result dialog with copyable output; custom
  commands and package operations show status and confirmation dialogs.
- The plugin is split into layered Gradle modules (`:core`, `:domain`, `:adb`, `:ui`) merged into the
  main plugin JAR; the project version is now 2.yyyy.MMdd.

### Fixed

- +/- button alignment stays stable on horizontal resize.
- Device bar label and tab strip margins align with the button outline.
- Device switch states refresh on the EDT when the selected device changes, switch snapshots are
  ignored when the selection changed mid-read, and the Private DNS hostname row no longer overlaps
  another switch row.
- Device switches no longer change state before confirmation and no longer open conflicting
  confirmation dialogs for the same click.
- Device actions report a missing device, uncaught failures and ADB errors as error-colored status
  text instead of failing silently; error summaries in result dialogs and Commands tab status
  labels (install, packages, file transfer) also render in the error color.
- adb is treated as a project-wide critical resource through a shared `AdbCriticalSection`: every
  adb invocation (user actions, device polling, switch refresh, directory listing and Connect by
  IP) is serialized through one `withAdb` mutex, and nested `withAdb` calls re-enter through a
  coroutine lock token instead of deadlocking. A single user-triggered action owns the user-action
  slot, so further clicks or key presses in any tab are rejected immediately with a busy dialog
  instead of being queued, while background adb work never rejects a user action. Bug report
  generation shows an in-progress status.
- Device switch, reboot and shut-down confirmations show the device name (`serial (model)`); a
  confirmed action is cancelled with a notice when the selected device changed while the dialog
  was open, and a switch is marked busy immediately after confirmation before waiting for the
  switch lock.
- Connect by IP rejects a connect attempt while a user action is running with a busy message,
  duplicate connects are ignored, and stale directory loads are discarded in the device tree
  popup.
- The resolved adb executable is cached per project and shared by the ADB service, device manager
  and custom command terminals; unused message keys were removed.
- Device Control and structured command failures (switch toggles, quick commands, system info,
  ART/battery/activity debug actions, Wm and Input builders) show visible feedback instead of
  failing silently.
- Permission presets load off the EDT with disposal-safe callbacks, configuration backup/restore
  and language import perform file reads off the EDT, the device poller pauses without listeners
  and caches the ADB path, and custom commands resolve the ADB executable path and report terminal
  launch failures.

## [1.2026.1225] - 2026-12-25

### Added

- Built-in English, Simplified Chinese, French and Russian UI resources with automatic system
  language detection (unsupported languages fall back to English) and a manual language selector in
  settings.
- External language pack import: UTF-8 `.properties` files stored under the IDE configuration
  directory (`postADB/languages/`) overlay the built-in bundle and appear in the language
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

- Visual PostADB tool window in Android Studio with a device selector bar, automatic device polling refresh, and Connect by IP for wireless debugging.
- Remote tab with D-pad and system key buttons, manual key event input with KEYCODE completion loaded from the installed Android SDK, and text sending with persisted history.
- Manual key input accepts completion labels, full or short KEYCODE names, and numeric key codes, resolving them to key values before sending.
- Device tab with quick commands for screen, rotation, day/night mode, Wi-Fi, mobile data, layout bounds, and reboot; a structured deeplink builder with history and copy actions; and a shell command console with output display.
- Application tab with APK installation through a file chooser or drag and drop, third-party package listing, package actions (Start, Force Stop, Wipe Data, Uninstall), and a generic Intent sender for broadcast, start activity, start service, and start foreground service with typed extras.
- Copy, Send, and History actions for Intent commands, with compatibility for previously saved broadcast history.
- Persistent dropdown history for manually edited inputs, including APK paths, Intent fields and extras, package names, deeplink fields, shell commands, and connect IP addresses.
- Settings page under Other Settings for configuring the maximum number of Intent and deeplink history records.
- Input hints for text fields and graceful fallback UI when the tool window fails to initialize.
- Serialized coroutine-based ADB command execution with process output draining, timeouts, and failure containment.
