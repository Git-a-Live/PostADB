# ADBToolsWithGUI

ADBToolsWithGUI brings a visual ADB control panel into Android Studio. It lets you control connected
devices and emulators, send intents and key events, build deeplinks, run shell commands and manage
installed applications without leaving the IDE or typing raw `adb` commands in a terminal.

## Features

- **Device selection bar**: lists visible ADB devices, keeps the current selection in sync with
  device polling and supports wireless debugging through **Connect by IP**.
- **Remote tab**:
  - D-pad and system key buttons (Back, Home, Menu, Volume-, Del, Volume+).
  - Manual key event field with completion for Android `KEYCODE_*` constants loaded from the
    installed Android SDK. Selected entries replace the field content, and the input accepts a
    completion label (`KEYCODE_BACK (4)`), a full name (`KEYCODE_BACK`), a short name (`BACK`) or a
    numeric key code (`4`).
  - Text input with send action and persisted history dropdown.
- **Device tab**:
  - Quick commands: screen off, wake, rotate clockwise/counter-clockwise, day/night mode, Wi-Fi and
    mobile data toggles, layout bounds and reboot.
  - Structured deeplink builder (Action, Scheme, Host, Path, Query) with Go, Copy and History.
  - Shell console that runs commands on the selected device and shows the output.
- **Application tab**:
  - APK installation through a file chooser or drag and drop.
  - Third-party package listing (`pm list packages -3`) and package actions: Start, Force Stop,
    Wipe Data and Uninstall.
  - Intent sender supporting `am broadcast`, `am start`, `am startservice` and
    `am start-foreground-service`, with fields for Action, Data, MIME Type, Category, Component,
    Package, Flags and Options, plus dynamically added typed extras (`--es`, `--esn`, `--ez`, `--ei`,
    `--el`, `--ef`, `--ed`, `--eu`, `--ecn`, `--eia`, `--ela`, `--efa`, `--esa`).
  - Send, Copy and History actions for generated intent commands.
- **Input experience**: placeholder hints for text fields and persistent dropdown history for every
  manually edited field (APK path, Intent fields and extras, package names, deeplink fields, shell
  command and connect IP). The tool window degrades gracefully if a section fails to initialize.
- **Settings**: under **Settings/Preferences | Other Settings | ADBToolsWithGUI** you can configure
  the maximum number of intent and deeplink history records (1-30, default 10).

## Requirements

- Android Studio with the Android plugin (`org.jetbrains.android`), based on IntelliJ Platform build
  `253.29346.138` or newer.
- Android SDK platform tools (`adb`) available through one of:
  - `sdk.dir` in the project's `local.properties`;
  - the `ANDROID_HOME` or `ANDROID_SDK_ROOT` environment variable;
  - `adb` on `PATH`.
- At least one Android SDK Platform installed for `KEYCODE_*` completion.

## Installation

Install `ADBToolsWithGUI` from **Settings/Preferences | Plugins | Marketplace**, or build the plugin
archive locally (see [Building from source](#building-from-source)) and install it with
**Install Plugin from Disk**.

## Usage

1. Open the **ADBToolsWithGUI** tool window on the right side of Android Studio.
2. Select a device in the top bar, or click **Connect by IP** and enter an address such as
   `192.168.1.100:5555`.
3. Choose a tab:
   - **Remote**: tap key buttons, type a key code or name and press **Send**, or send text.
   - **Device**: run quick commands, build a deeplink, or execute shell commands.
   - **Application**: install an APK, load packages, run package actions, or compose and send an
     intent. Use **History** to reload a previous command and **Copy** to place it on the clipboard.
4. All manually entered values are stored in per-field dropdown histories and truncated to their
   history limits.

## Building from source

The project uses Kotlin 2.4, Gradle 9.9.4 (wrapper configured with a Tencent Cloud mirror) and the
IntelliJ Platform Gradle Plugin 2.20.1. It is compiled against a local Android Studio installation
when one is found; otherwise Gradle downloads Android Studio `2026.2.3.7`.

Local Android Studio resolution order:

1. `-PandroidStudioPath=<path>` Gradle property;
2. `ANDROID_STUDIO_HOME` environment variable;
3. `androidStudioPath` in `local.properties` (ignored by Git);
4. JetBrains Toolbox `state.json`;
5. default platform installation directories.

Common commands:

```bash
./gradlew compileKotlin          # compile the plugin
./gradlew test                   # run unit tests
./gradlew runIde                 # start a sandbox Android Studio with the plugin
./gradlew verifyPlugin           # verify plugin compatibility
./gradlew buildPlugin            # produce the plugin ZIP in build/output
```

Predefined run configurations are also available in `.run/`.

## Project layout

```text
.
├── src/main/kotlin/com/gitalive
│   ├── AdbToolWindowFactory.kt   Tool window registration and startup fallback
│   ├── model/                    Device, key event and key code models
│   ├── domain/                   Pure command codecs, escape helpers and shell command templates
│   ├── services/                 ADB service, device manager, SDK locator, key catalog, persistence
│   └── ui/
│       ├── view/                 Passive view interfaces
│       ├── presenter/            Coroutine-based presenters (MVP)
│       ├── HistoryFields.kt      Input fields with persisted dropdown history
│       └── *Panel.kt             Swing views and dialogs
├── src/main/resources
│   ├── META-INF/plugin.xml       Plugin configuration
│   ├── icons/                    Tool window icons
│   └── messages/                 English UI message bundle
├── src/test/kotlin               Unit tests for codecs, presenters, SDK lookup and state loading
├── build.gradle.kts              Build and dependency configuration
├── gradle.properties             Gradle properties
└── settings.gradle.kts           Repositories and plugin management
```

## Architecture notes

- The UI follows a passive MVP layout: panels implement view interfaces, presenters coordinate
  services and expose state through coroutines, and the domain layer holds pure command encoding,
  decoding and escaping logic.
- ADB commands for a tool window are serialized through a single-threaded coroutine dispatcher so
  rapid actions keep submission order and status updates stay consistent.
- External ADB processes run in coroutines with output draining and enforced timeouts; failures are
  surfaced in the UI instead of blocking the IDE.

## Repository

Source code and issue tracking: <https://github.com/Git-a-Live/ADBToolsWithGUI>

## License

Licensed under the Apache License, Version 2.0. See [LICENSE](LICENSE) and [NOTICE](NOTICE) for details.
