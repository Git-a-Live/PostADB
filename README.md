# ADBToolsWithGUI

[![English](https://img.shields.io/badge/README-English-lightgrey.svg)](#) [![简体中文](https://img.shields.io/badge/README-%E7%AE%80%E4%BD%93%E4%B8%AD%E6%96%87-blue.svg)](README.zh-CN.md)

ADBToolsWithGUI brings a visual ADB control panel into Android Studio. It lets you control connected
devices and emulators, send intents and key events, build and launch deeplinks, run shell or full
`adb` commands with saved custom commands, and manage installed applications without leaving the
IDE or typing raw commands in a terminal.

## Features

- **Device selection bar**: lists visible ADB devices, keeps the current selection in sync with
  device polling and supports wireless debugging through **Connect by IP**.
- **Commands tab**:
  - Structured deeplink builder (Action, Scheme, Host, Path, Query) with Go, Copy and History.
  - Structured Monkey stress-test builder (package, event count, seed, throttle, verbosity,
    ignore-crashes/timeouts flags and extra options) with Run, Stop, Copy and History.
  - **Custom Commands** console: a multi-line, scrollable input that accepts either a plain shell
    command (`dumpsys battery`) or a full adb command (`adb install -r "C:/builds/app x.apk"`,
    `adb push`, `adb shell ...`). While typing, matching entries from command history and saved
    commands are offered as completion. **Save** pins the command as a button, **History** opens the
    persisted command history, **Run** executes on the selected device and prints the output in the
    console area. Saved commands are shown as clickable buttons with a delete control.
- **Device tab**:
  - Quick commands: screen off, wake, rotate clockwise/counter-clockwise, day/night mode, Wi-Fi and
    mobile data toggles, layout bounds, reboot, temporary root and filesystem remount.
  - D-pad and system key buttons (Back, Home, Menu, Volume-, Del, Volume+).
  - Manual key event field with completion for Android `KEYCODE_*` constants loaded from the
    installed Android SDK. Selected entries replace the field content, and the input accepts a
    completion label (`KEYCODE_BACK (4)`), a full name (`KEYCODE_BACK`), a short name (`BACK`) or a
    numeric key code (`4`).
  - Text input with send action and persisted history dropdown.
- **Application tab**:
  - Installation through a file chooser or drag and drop for `.apk`, `.apkm` and `.apks` files.
    Single APKs are installed with `adb install -r`; `.apkm`/`.apks` archives are unpacked to a
    temporary directory and installed with `adb install-multiple -r`, then cleaned up. bundletool
    APK sets (`toc.pb`) are detected and reported with a `bundletool install-apks` hint. `.aab`
    files are recognised and reported as not directly installable, with guidance to build an APK
    set first.
  - Third-party package listing (`pm list packages -3`) and package actions: Start, Force Stop,
    Wipe Data and Uninstall.
  - Intent sender supporting `am broadcast`, `am start`, `am startservice` and
    `am start-foreground-service`, with fields for Action, Data, MIME Type, Category, Component,
    Package, Flags and Options, plus dynamically added typed extras (`--es`, `--esn`, `--ez`, `--ei`,
    `--el`, `--ef`, `--ed`, `--eu`, `--ecn`, `--eia`, `--ela`, `--efa`, `--esa`).
  - Send, Copy and History actions for generated intent commands.
- **Internationalization**:
  - Built-in English, Simplified Chinese, French and Russian UI resources.
  - On startup the plugin detects the system language (`zh*`, `fr*`, `ru*` map to the matching
    built-in language; every other language falls back to English). The language can be switched
    manually in settings.
  - External language packs can be imported as UTF-8 `.properties` files; they are stored in the
    IDE configuration directory under `adbToolsWithGUI/languages/<id>.properties`, overlay the
    built-in bundle (untranslated keys fall back to English) and appear in the language selector
    without rebuilding the plugin. A template of the current system language (or English) can be
    exported from settings as a starting point.
- **Input experience**: placeholder hints, persistent dropdown history for manually edited fields
  (APK path, Intent fields and extras, package names, deeplink fields, connect IP), and hover
  tooltips showing the full label only when a button label is clipped by its width. The tool window
  degrades gracefully if a section fails to initialize.
- **Settings** under **Settings/Preferences | Other Settings | ADBToolsWithGUI**:
  - maximum number of intent and deeplink history records (1-30, default 10);
  - UI language selector (Auto / English / 简体中文 / Français / Русский / imported languages);
  - import language resource and export template actions.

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
   - **Application**: install an APK/APKM/APKS, load packages, run package actions, or compose and
     send an intent. Use **History** to reload a previous command and **Copy** to place it on the
     clipboard.
   - **Commands**: type a shell or full adb command in **Custom Commands**, save it for reuse,
     browse history, and read the output in the console area; build and launch a deeplink; build and
     run Monkey stress tests.
   - **Device**: run quick commands, tap key buttons, send text, or transfer files.
4. Manually entered values are stored in per-field dropdown histories and truncated to their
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

Plugin signing is optional and configured through `local.properties` (ignored by Git):

```properties
signing.privateKeyFile=<absolute path to private.pem>
signing.certificateChainFile=<absolute path to chain.crt>
```

When both keys are present, `signPlugin` signs the built archive and `verifyPluginSignature`
validates it.

Common commands:

```bash
./gradlew compileKotlin          # compile the plugin
./gradlew test                   # run unit tests
./gradlew runIde                 # start a sandbox Android Studio with the plugin
./gradlew verifyPlugin           # verify plugin compatibility
./gradlew buildPlugin            # produce the plugin ZIP in build/output
./gradlew signPlugin             # sign the plugin ZIP when signing keys are configured
```

Predefined run configurations are also available in `.run/`.

## Project layout

```text
.
├── src/main/kotlin
│   ├── MyMessageBundle.kt        Language resolution with built-in and imported bundles
│   ├── ExternalLanguageRegistry.kt  Imported language packs and template export
│   └── com/gitalive
│       ├── AdbToolWindowFactory.kt   Tool window registration, fallback and refresh
│       ├── model/                Device, key event and key code models
│       ├── domain/               Command codecs, tokenizer, split APK extractor, shell templates
│       ├── services/             ADB service, device manager, SDK locator, key catalog, history state
│       ├── settings/             Persisted settings and settings page
│       └── ui/
│           ├── view/             Passive view interfaces
│           ├── presenter/        Coroutine-based presenters (MVP)
│           ├── ButtonEffects.kt  Button styling and overflow tooltips
│           ├── HistoryFields.kt  Input fields with persisted dropdown history
│           └── *Panel.kt         Swing views and dialogs
├── src/main/resources
│   ├── META-INF/plugin.xml       Plugin configuration
│   ├── icons/                    Tool window icons
│   └── messages/                 UI bundles: base (English), zh, fr, ru
├── src/test/kotlin               Unit tests for codecs, presenters, concurrency, i18n, state loading
├── build.gradle.kts              Build, signing and dependency configuration
├── gradle.properties             Gradle properties
└── settings.gradle.kts           Repositories and plugin management
```

## Architecture notes

- The UI follows a passive MVP layout: panels implement view interfaces, presenters coordinate
  services and expose state through coroutines, and the domain layer holds pure command encoding,
  decoding, tokenization and escaping logic.
- All ADB work in a tool window is serialized through a single-permit coroutine dispatcher so rapid
  actions keep submission order and status updates stay consistent. A new command cancels the
  previous one; cancellation terminates the running process and suppresses its stale output.
- Presenter state and UI updates run on the IDE event dispatch thread; background work resumes back
  to that thread before touching views or persisted settings.
- External ADB processes run in coroutines with output draining and enforced timeouts; failures are
  surfaced in the UI instead of blocking the IDE.
- UI text goes through a plugin-managed `ResourceBundle` that overlays imported language packs on
  top of the built-in bundles, so adding a language requires no code changes or new release.

## Repository

Source code and issue tracking: <https://github.com/Git-a-Live/ADBToolsWithGUI>

## License

Licensed under the Apache License, Version 2.0. See [LICENSE](LICENSE) and [NOTICE](NOTICE) for details.
