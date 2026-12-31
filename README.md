# PostADB

[![English](https://img.shields.io/badge/README-English-lightgrey.svg)](#) [![简体中文](https://img.shields.io/badge/README-%E7%AE%80%E4%BD%93%E4%B8%AD%E6%96%87-blue.svg)](README.zh-CN.md)

[![JetBrains Marketplace](https://img.shields.io/badge/JetBrains_Marketplace-PostADB-orange)](https://plugins.jetbrains.com/plugin/37844-postadb) [![Version](https://img.shields.io/jetbrains/plugin/v/37844?label=version)](https://plugins.jetbrains.com/plugin/37844-postadb/versions) [![Downloads](https://img.shields.io/jetbrains/plugin/d/37844?label=downloads)](https://plugins.jetbrains.com/plugin/37844-postadb)

PostADB brings a visual ADB control panel into Android Studio. It lets you control connected
devices and emulators, toggle device settings, run debug actions, build and launch structured
ADB commands, manage installed applications and files, and keep reusable custom commands without
leaving the IDE.

<!-- plugin-description:start -->
**PostADB** adds a visual ADB control panel to Android Studio so you can operate connected devices and emulators without typing adb commands in a terminal.

- **Structured Commands**: Intent sender with typed extras; Permission grant/revoke with a filterable AOSP permission presets list; Monkey stress-test builder with structured options; deeplink builder with key/value query rows and extra options; Gesture Input, Key Input (single key and key combination) and multi-line Text Input builders; Wm commands; Settings read/write (settings get/put/delete/list, confirmation before writes and deletes, and a filterable Device keys picker); Content Provider operations with typed bindings; APK/APKM/APKS installation with install options, target user and ABI, with bundletool guidance for .apks sets and .aab bundles; third-party package operations; and file push with a device directory tree picker.
- **Device Control**: switches for Wi-Fi, Mobile Data, Airplane Mode, Bluetooth, Private DNS, Show Taps, Pointer Location, Force RTL, Stay Awake While Charging, Don't Keep Activities and Disable Animations, plus a day/night mode selector (state read from the device and changes confirmed); D-pad, Reboot and Shut Down with confirmations (disabled while no device is selected); debug tools for Temporary Root, Make Filesystem Writable, Device System Info, Bug Report, ART Compile State, Battery State, Activity Snapshot, Connectivity Diagnostics and Network Stats; and links to Running Devices, Logcat and Profiler.
- **Custom Commands**: multi-line command input for adb and shell commands, optional remark, an ADB Help link, execution in the IDE terminal, and a persisted command list with per-item and batch deletion.
- **History and convenience**: persistent dropdown history for manual inputs, per-builder command history with configurable limits for Intent, Deeplink, Monkey, Content, Permission, Input, Key Input, Wm and Settings, input hints, clipped-label hover tooltips, and unified result dialogs with copyable output.
- **Configuration and languages**: settings for history limits, default Monkey debug flags and configuration backup/restore; built-in English, Simplified Chinese, French and Russian UI with automatic language detection, manual switching and import/export of external language packs.

ADB commands target the device selected in the tool window. Wireless devices can be attached with Connect by IP; a selected TCP/IP device can be disconnected from the device bar.

**Requirements:** Android Studio with the Android plugin and the bundled Terminal plugin, and Android SDK platform tools (adb) available on the machine.
<!-- plugin-description:end -->

## Features

- **Device selection bar**: lists visible ADB devices, keeps the current selection in sync with
  device polling, supports wireless debugging through **Connect by IP** (the dialog shows the
  connection result inline, refreshes the device list, selects the new device and closes on
  success), and offers **Disconnect** for the selected TCP/IP device (`host:port`) after
  confirmation. Disconnect is unavailable for USB and emulator serials and while no device is
  selected; `adb disconnect` failures are reported in an error dialog.
- **Structured Commands tab**:
  - **Intent**: a structured sender supporting `am broadcast`, `am start`, `am startservice` and
    `am start-foreground-service`, with fields for Action, Data, MIME Type, Category, Component,
    Package, Flags, Options and Display ID, plus dynamically added typed extras (`--es`, `--esn`,
    `--ez`, `--ei`, `--el`, `--ef`, `--ed`, `--eu`, `--ecn`, `--eia`, `--ela`, `--efa`, `--esa`)
    with add/remove row buttons. Send, Copy and History actions.
  - **Permissions**: `pm grant` and `pm revoke` with package, permission and user fields, plus a
    filterable AOSP permission preset list loaded from the highest installed Android SDK, or from a
    cache / the official Android developer documentation (outside mainland China only the global
    site is queried; in a confirmed mainland China environment the global site and the China
    mirror are queried in parallel and the first successful response wins, with a near-simultaneous
    tie preferring the global site). Apply, Copy and History actions.
  - **Monkey**: a structured stress-test builder (package, event count, seed, throttle, verbosity
    level, ignore-crashes/ignore-timeouts flags) with structured option rows: 34 AOSP `monkey`
    flags with localized descriptions and a value field, boolean switches that hide the value
    field, custom flags, and add/remove row buttons. Run, Stop, Copy and History actions.
  - **Deeplink**: a structured deeplink builder (Action, Scheme, Host, Path, key/value Query rows
    with add/remove buttons, Display ID and Extra options such as `-p`, `-n`, `-f` or `-W`
    appended after the `-d` URI) with Go, Copy and History actions; Go runs the complete
    `am start` command including `--display` and the extra options.
  - **Gesture Input**: a structured gesture builder (tap, swipe, drag and drop, roll, motion
    event) with source, coordinates, duration, motion action and Display ID; Run, Copy and
    History actions.
  - **Key Input**: Single key and Key combination modes. Single key sends `input [-d] keyevent`
    with `KEYCODE_*` completion loaded from the installed Android SDK,
    `--longpress`/`--doubletap`/`--async` options, delay and hold-duration fields (with a conflict
    hint); Key combination sends `input [-d] keycombination [-t <ms>] <key> <key>...`, hides the
    keyevent-only options, reuses the hold-duration field as `-t`, completes `KEYCODE_*` names
    token by token and requires at least two key codes (inline hint). Copy, History and Send
    actions; sent key commands are kept in a persisted Key History list.
  - **Text Input**: a multi-line text area with placeholder, Display ID field and Clear all,
    History and Send actions; sent texts are stored in the text history dialog.
  - **Wm**: display size, density, scaling and dismiss keyguard commands with Set/Reset actions,
    Display ID targeting for size, density and scaling, and history.
  - **Settings**: `settings get`, `put`, `delete` and `list` commands for the `system`, `secure`
    and `global` namespaces, with an optional user field (blank targets system user 0; numeric
    IDs, `current` and `cur` are accepted) and confirmed `put`/`delete` changes. A **Device keys**
    button reads all entries of the selected namespace with `settings list <namespace>` into a
    filterable key/value table and fills the selected entry into the form. Run, Copy and History
    actions.
  - **Content Provider**: `content` query, insert, update, delete and call commands with URI,
    user, projection, selection, sort, method, argument and typed bindings with add/remove row
    buttons.
  - **Install**: install `.apk`, `.apkm` and `.apks` files through a file chooser or drag and drop.
    Single APKs use `adb install`; `.apkm`/`.apks` archives are unpacked to a temporary directory
    and installed with `adb install-multiple`, then cleaned up. Install option toggles (`-r`, `-d`,
    `-g`, `-t`, `--instant`, `--force-sdk`, `--streaming`), target user and ABI fields are
    available. bundletool APK sets (`toc.pb`) are reported with
    `bundletool install-apks --apks=<app>.apks`, and `.aab` bundles are reported with
    `bundletool build-apks --bundle=<app>.aab --output=<app>.apks` followed by
    `bundletool install-apks --apks=<app>.apks`.
  - **Operations**: loads third-party packages (`pm list packages -3`) into a filterable popup and
    executes Start, Force Stop, Wipe Data, Uninstall, Disable or Enable for the selected package
    and target user.
  - **File Transfer**: pushes a local file (file chooser or drag and drop) to a device path with
    presets and a device directory tree picker; links to Device Explorer for pulling files.
- **Device Control tab**:
  - **Device Switches**: Wi-Fi, Mobile Data, Airplane Mode, Bluetooth, Private DNS (with a
    validated hostname row), Show Taps, Pointer Location, Force RTL, Stay Awake While Charging,
    Don't Keep Activities and Disable Animations, plus a three-option day/night mode selector
    (Day / Night / Auto; custom-schedule and unknown states are shown as a current-state label).
    States are read from the device, a change requires confirmation, and the state is re-read from
    the device afterwards.
  - **Device Operations**: a D-pad cluster (up/left/OK/right/down), Reboot and Shut Down with
    confirmation dialogs (both disabled while no device is selected; Shut Down uses the
    destructive red button style), and footer links that open the Running Devices and Logcat tool
    windows.
  - **Device Debug**: Temporary Root (`adb root`, shown in a result dialog), Make Filesystem
    Writable (`adb remount`), Device System Info dialog with per-item copy, Generate Bug Report
    (saved under the project's `bugreports/` directory), ART Compile State for the foreground
    app, Battery State (`dumpsys battery` raw output), Activity Snapshot (top activity, current
    focus, focused app and top package), Connectivity Diagnostics (`dumpsys connectivity` raw
    output) and Network Stats (`dumpsys netstats detail` raw output), plus a footer link that opens
    the Profiler tool window.
- **Custom Commands tab**: a multi-line command input accepting `adb ...` commands and ADB shell
  commands, an optional remark and a command input hint. An **ADB Help** link opens a new
  terminal tab running `adb help`. Run executes the command in a new IDE terminal tab; Save
  persists it to a list (up to 100 commands, duplicates rejected) with per-item Run/Delete and
  batch deletion confirmed in dialogs.
- **Internationalization**:
  - Built-in English, Simplified Chinese, French and Russian UI resources.
  - On startup the plugin detects the system language (`zh*`, `fr*`, `ru*` map to the matching
    built-in language; every other language falls back to English). The language can be switched
    manually in settings.
  - External language packs can be imported as UTF-8 `.properties` files; they are stored in the
    IDE configuration directory under `postADB/languages/<id>.properties`, overlay the
    built-in bundle (untranslated keys fall back to English) and appear in the language selector
    without rebuilding the plugin. A template of the current system language (or English) can be
    exported from settings as a starting point.
- **Input experience**: placeholder hints, persistent dropdown history for manually edited fields
  (APK path, Intent fields and extras, package names, deeplink fields and query key/value rows,
  Monkey option values, connect IP, Settings keys/values), per-builder command history including
  Key Input history, hover tooltips showing the full label only when a button label is clipped by
  its width, and inline error text shown in the platform error color. The tool window degrades
  gracefully if a tab or the settings page fails to initialize.
- **Settings** under **Settings/Preferences | Other Settings | PostADB**:
  - maximum number of history records for Intent, Deeplink, Monkey, Content, Permission, Input,
    Key Input, Wm and Settings commands (1-30, default 10);
  - default Monkey debug flags (ignore crashes / ignore timeouts);
  - UI language selector (Auto / English / 简体中文 / Français / Русский / imported languages);
  - language resource import and template export actions;
  - configuration backup and restore as a zip archive containing settings, histories and imported
    language packs; restoring overwrites the current configuration after confirmation;
  - a project homepage link at the bottom of the settings page that opens the GitHub repository.

## Requirements

- Android Studio with the Android plugin (`org.jetbrains.android`) and the bundled Terminal plugin
  (`org.jetbrains.plugins.terminal`), based on IntelliJ Platform build `253.29346.138` or newer.
- Android SDK platform tools (`adb`) available through one of:
  - `sdk.dir` in the project's `local.properties`;
  - the `ANDROID_HOME` or `ANDROID_SDK_ROOT` environment variable;
  - `adb` on `PATH`.
- At least one Android SDK Platform installed for `KEYCODE_*` completion and offline AOSP
  permission presets (permission presets fall back to a cache or the official documentation).

## Installation

Install `PostADB` from **Settings/Preferences | Plugins | Marketplace**, or build the plugin
archive locally (see [Building from source](#building-from-source)) and install it with
**Install Plugin from Disk**.

## Usage

1. Open the **PostADB** tool window on the right side of Android Studio.
2. Select a device in the top bar, click **Connect by IP** and enter an address such as
   `192.168.1.100:5555` (failures are shown inline in the dialog; a successful connection selects
   the device), or click **Disconnect** to close a selected TCP/IP connection after confirmation.
3. Choose a tab:
   - **Structured Commands**: use the Intent, Permissions, Monkey, Deeplink, Input, Wm, Settings,
     Content Provider, Install, Operations and File Transfer sub-tabs. Use **History** to reload a
     previous command and **Copy** to place it on the clipboard.
   - **Device Control**: toggle device switches, pick the day/night mode, use the D-pad, reboot or
     shut down the device, run debug and network diagnostics, and open Running Devices, Logcat or
     Profiler from the footer links.
   - **Custom Commands**: execute ad-hoc commands in the IDE terminal and save recurring commands
     for reuse or batch cleanup.
4. Manually entered values are stored in per-field dropdown histories and truncated to their
   history limits.

## Building from source

The project uses Kotlin 2.4.0, Gradle 9.9.4 (wrapper configured with a Tencent Cloud mirror) and
the IntelliJ Platform Gradle Plugin 2.20.1. Classes are compiled with a Java 21 toolchain to match
the runtime of the minimum supported Android Studio.

The build distinguishes CI from local environments through the standard CI signals (`CI=true`,
with `GITHUB_ACTIONS=true` also recognized for GitHub Actions):

- **CI**: uses the official repositories and the pinned Gradle-managed Android Studio
  `2026.2.3.7`; allows compatibility verification, signing and Marketplace publishing
  (`verifyPlugin`, `signPlugin`, `verifyPluginSignature`, `publishPlugin`).
- **Local machine in mainland China** (CN locale or mainland China time zones): uses mainland
  mirrors for plugin and dependency resolution and requires an installed local Android Studio;
  local builds never download Android Studio and fail with configuration guidance when none is
  found.
- **Local machine outside mainland China**: uses the official repositories and follows the same
  local Android Studio requirement.

In both local cases, compilation, tests, packaging (`buildPlugin`) and `runIde` are available,
while CI-only tasks — compatibility verification, signing and Marketplace publishing
(`verifyPlugin`, `signPlugin`, `verifyPluginSignature`, `publishPlugin`) — are rejected.

Local Android Studio resolution order:

1. `-PandroidStudioPath=<path>` or `-PandroidStudioPaths=<path1>,<path2>` Gradle properties;
2. `ANDROID_STUDIO_HOME` environment variable;
3. `androidStudioPath` / `androidStudioPaths` in `local.properties` (ignored by Git);
4. JetBrains Toolbox `state.json`;
5. default platform installation directories.

Plugin signing is only needed for the CI-only signing and verification tasks; local development
and `buildPlugin` produce an unsigned ZIP without any signing configuration.

In CI, the **Release** workflow injects the private key and certificate chain from the
`PRIVATE_KEY` and `CERTIFICATE_CHAIN` repository secrets (PEM contents passed to Gradle through
the environment); `local.properties` is ignored by Git and is not used on CI.

To run `signPlugin` or `verifyPluginSignature` on a local machine, lift the CI-only restriction
first, either by running with `CI=true` (or `GITHUB_ACTIONS=true`), which also switches the build
to the CI path (official repositories and the Gradle-managed Android Studio `2026.2.3.7`,
downloaded on demand instead of using the installed local IDE), or by removing the
`ciOnlyTaskNames` restriction from `build.gradle.kts`. Then provide the key paths in one of the
following ways, from highest to lowest priority:

1. `local.properties` (ignored by Git):

   ```properties
   signing.privateKeyFile=<absolute path to private.pem>
   signing.certificateChainFile=<absolute path to chain.crt>
   ```

2. Gradle properties `-Psigning.privateKeyFile=<path>` and
   `-Psigning.certificateChainFile=<path>`;
3. environment variables `SIGNING_PRIVATE_KEY_FILE` and `SIGNING_CERTIFICATE_CHAIN_FILE`.

With both paths resolved, `signPlugin` signs the built archive into a `-signed.zip` and
`verifyPluginSignature` validates it. The `zipSigner("0.1.45")` dependency is already declared in
`build.gradle.kts`, so no `signing.cliPath` is required.

Local development and packaging (uses the installed local Android Studio):

```bash
./gradlew compileKotlin          # compile the plugin
./gradlew compileTestKotlin      # compile unit tests
./gradlew test                   # run unit tests
./gradlew buildPlugin            # produce the unsigned plugin ZIP in build/output
./gradlew runIde                 # start a sandbox Android Studio with the plugin
```

CI only (compatibility verification, signing and Marketplace publishing fail when invoked locally):

```bash
./gradlew verifyPlugin           # verify plugin compatibility against IDE builds
./gradlew signPlugin             # sign the plugin ZIP when signing keys are configured
./gradlew verifyPluginSignature  # validate the signed plugin ZIP
./gradlew publishPlugin          # publish the signed plugin to JetBrains Marketplace (needs PUBLISH_TOKEN)
```

Compatibility verification, signing and Marketplace publishing (`verifyPlugin`, `signPlugin`,
`verifyPluginSignature`, `publishPlugin`) are restricted to CI environments (`CI=true` or
`GITHUB_ACTIONS=true`) and run in CI workflows (for example, `.github/workflows`). If you really
need to run them locally, configure the required environment and adjust `build.gradle.kts`
yourself. Predefined run configurations are also available in `.run/`.

Release metadata is prepared from the `[Unreleased]` changelog section and the marked
`plugin-description` block in `README.md` before tagging:

```bash
./gradlew updateChangelog updatePluginXmlChangeNotes updatePluginXmlDescription -PpluginVersion=<version>
```

`updateChangelog` promotes `[Unreleased]` in `CHANGELOG.md` and `CHANGELOG.zh-CN.md` to
`## [<version>] - <date>` and prepends a new empty `[Unreleased]` section;
`updatePluginXmlChangeNotes` writes the matching English changelog section into
`src/main/resources/META-INF/plugin.xml` as `<change-notes>`; `updatePluginXmlDescription`
renders the `plugin-description` block in `README.md` into plugin.xml as `<description>`.
`patchPluginXml` applies the same description and the current release changelog section to the
packaged `plugin.xml`. The **Prepare Release** workflow runs all three tasks, verifies
compilation, tests, `verifyPlugin` and `buildPlugin`, commits the metadata to `develop` and
merges the `develop` → `master` pull request. The **Release** workflow is triggered by a `v*` tag
or a manual version input, derives the release version, verifies that both changelogs contain the
version section and that `plugin.xml` has `<change-notes>`, then builds, signs, publishes the
GitHub release and uploads the plugin to JetBrains Marketplace.

## Project layout

```text
.
├── core/                         Message bundle, models, constants and settings (depended on by all modules)
│   └── src/main/kotlin
│       ├── MyMessageBundle.kt        Language resolution with built-in and imported bundles
│       └── com/gitalive
│           ├── ExternalLanguageRegistry.kt  Imported language packs and template export
│           ├── PluginConstants.kt           Plugin display name constant
│           ├── model/                  Device, key event, key code and custom command models
│           └── settings/               Persisted settings (AdbToolsSettings)
├── domain/                       Pure command codecs, tokenizer, split APK extractor,
│   └── src/main/kotlin           device switch/debug codecs, system info report, shell commands
│       └── com/gitalive/domain/
├── adb/                          ADB service and process runner, device manager, SDK locator,
│   └── src/main/kotlin           key/KEYCODE and AOSP permission catalogs, history state,
│       └── com/gitalive/services/ terminal launchers, AdbCriticalSection, AdbConflictDetector,
│                                 AdbResourceConflictMonitor
├── ui/                           Swing views, section builders, dialogs and presenters (MVP)
│   └── src/main/kotlin/com/gitalive/ui/
│       ├── view/                 Passive view interfaces
│       ├── presenter/            Coroutine-based presenters (MVP)
│       ├── ButtonEffects.kt      Button styling and overflow tooltips
│       ├── HistoryFields.kt      Input fields with persisted dropdown history
│       ├── *Panel.kt             Swing views, section builders and dialogs
│       └── *Sections.kt          Structured command and device control section builders
├── src/main/kotlin
│   └── com/gitalive
│       ├── AdbToolWindowFactory.kt   Tool window registration, fallback and refresh
│       └── settings/                 Settings page (AdbToolsConfigurable) and configuration backup
├── src/main/resources
│   ├── META-INF/plugin.xml       Plugin configuration
│   ├── icons/                    Tool window and action icons
│   └── messages/                 UI bundles: base (English), zh, fr, ru
├── */src/test/kotlin             Unit tests per module: codecs, presenters, concurrency, i18n,
│                                 settings loading and configuration backup
├── build.gradle.kts              Build, signing and dependency configuration (root plugin module)
├── gradle/libs.versions.toml     Version catalog
├── gradle.properties             Gradle properties
├── settings.gradle.kts           Repositories, plugin management and module includes
└── .github/workflows/            CI workflows: build (verify, test, package), prepare-release
                                  (promote changelog and plugin.xml change-notes, merge to master)
                                  and release (sign, publish)
```

## Architecture notes

- The plugin is split into layered Gradle modules with a one-way dependency direction:
  `:core` ← `:domain` ← `:adb` ← `:ui` ← the root plugin module. Submodules are merged into the
  main plugin JAR via `pluginComposedModule`; the root module holds only the tool window factory,
  the settings page and the configuration backup.
- The UI follows a passive MVP layout: panels implement view interfaces, presenters coordinate
  services and expose state through coroutines, and the domain layer holds pure command encoding,
  decoding, tokenization, parsing and escaping logic.
- ADB is a critical resource coordinated by an application-scoped `AdbCriticalSection`: every adb
  invocation (user actions, device polling, switch refresh, directory listing and Connect by IP)
  is serialized through one `withAdb` mutex shared by all IDE project windows, and nested
  `withAdb` calls re-enter through a coroutine lock token instead of deadlocking. A single
  user-triggered action owns the user-action slot: further clicks or key presses in any tab are
  rejected immediately with a busy dialog instead of being queued, while background adb work never
  rejects a user action (a running bug report shows an in-progress status). Monkey Stop cancels the
  running Monkey command before issuing `killall monkey`; cancelling pending work (for example,
  closing the tool window) terminates its running adb process and suppresses stale output.
- Resources held outside the IDE are detected by the application-level, project-shared
  `AdbResourceConflictMonitor`: a failing or timed-out adb call triggers a debounced probe of
  processes listening on port 5037 (`netstat`/`tasklist` on Windows) and of long-running external
  `adb` clients (PowerShell CIM on Windows, `ps` on other hosts). A non-adb listener on port 5037,
  a server version mismatch, a daemon start failure or a long-running external adb client is
  reported as a banner above the device bar; port hijacking and external clients also offer Copy
  PID / Copy command actions (when a PID is known). The plugin only reports and never kills
  processes or restarts the adb server. When a later adb call succeeds, the banner clears after a
  short delay.
- Device switch and day/night mode changes and device-change refreshes share a mutex, so rapid
  toggles cannot interleave apply/refresh sequences. Switch, night-mode, reboot and shut-down
  confirmations show the target device name, the selection is re-checked after confirmation,
  switches are marked busy immediately, and every toggle is followed by a full state refresh read
  through one marked adb shell command (the previous snapshot is kept when that combined read
  fails).
- The Settings tab validates the user field before any adb call (numeric ID, `current` or `cur`),
  quotes values containing shell-significant characters, confirms `put` and `delete`, and shows
  `settings list` entries in a filterable key/value dialog that fills the selected entry back into
  the form.
- Presenter state and UI updates run on the IDE event dispatch thread; background work resumes back
  to that thread before touching views or persisted settings.
- External ADB processes run in coroutines with output draining, a 1,048,576-character output cap
  and enforced timeouts; failures are surfaced in the UI instead of blocking the IDE. The adb
  executable path is resolved once per project (local.properties, ANDROID_HOME / ANDROID_SDK_ROOT,
  then PATH) and shared by the ADB service, device manager and custom command terminals.
- Custom commands execute through the IDE terminal; configuration backup produces a versioned zip
  containing settings, histories and imported language packs, and validates it before restoring.
- UI text goes through a plugin-managed `ResourceBundle` that overlays imported language packs on
  top of the built-in bundles, so adding a language requires no code changes or new release.

## Repository

Source code and issue tracking: <https://github.com/Git-a-Live/PostADB>

## License

Licensed under the Apache License, Version 2.0. See [LICENSE](LICENSE) and [NOTICE](NOTICE) for details.
