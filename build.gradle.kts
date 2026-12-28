import groovy.json.JsonSlurper
import org.gradle.api.GradleException
import org.gradle.api.provider.ValueSource
import org.gradle.api.provider.ValueSourceParameters
import org.jetbrains.intellij.platform.gradle.TestFrameworkType
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Properties
import java.util.concurrent.TimeUnit

plugins {
    id("org.jetbrains.kotlin.jvm")
    id("org.jetbrains.changelog")
    id("org.jetbrains.intellij.platform")
}

// Date-based project version (2.yyyy.MMdd, Beijing time) exposed as a configuration-cache input via ValueSource.
abstract class BuildDateVersionValueSource : ValueSource<String, ValueSourceParameters.None> {
    override fun obtain(): String {
        val date = LocalDate.now(ZoneId.of("Asia/Shanghai")).format(DateTimeFormatter.ofPattern("yyyy.MMdd"))
        return "2.$date"
    }
}

// Allow an explicit release version, e.g. -PpluginVersion=2.2026.1225 or the workflow env var.
val configuredVersion: String? = providers.gradleProperty("pluginVersion").orNull?.trim()?.takeIf { it.isNotEmpty() }
    ?: providers.environmentVariable("PLUGIN_VERSION").orNull?.trim()?.takeIf { it.isNotEmpty() }
version = configuredVersion ?: providers.of(BuildDateVersionValueSource::class) {}.get()

// Treat any standard CI environment (CI=true, with GITHUB_ACTIONS=true as a fallback) as CI.
val isCi: Boolean =
    providers.environmentVariable("CI").orNull.equals("true", ignoreCase = true) ||
        providers.environmentVariable("GITHUB_ACTIONS").orNull.equals("true", ignoreCase = true)

// Render Markdown fragments and plugin documentation blocks into plugin.xml HTML.
object PluginDocs {
    fun renderMarkdownHtml(section: String): String {
        fun escapeHtml(raw: String): String = raw
            .replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;")
        fun inlineMarkdown(raw: String): String = escapeHtml(raw)
            .replace(Regex("\\*\\*(.+?)\\*\\*"), "<b>$1</b>")
            .replace(Regex("`([^`]+)`"), "<code>$1</code>")
        return buildString {
            var inList = false
            var openItem = false
            var pending = ""
            fun flushPending() {
                if (pending.isNotBlank()) {
                    append("<p>").append(inlineMarkdown(pending.trim())).append("</p>")
                    pending = ""
                }
            }
            fun closeItem() {
                if (openItem) {
                    append("</li>")
                    openItem = false
                }
            }
            fun closeList() {
                closeItem()
                if (inList) {
                    append("</ul>")
                    inList = false
                }
            }
            fun item(content: String) {
                if (!inList) {
                    append("<ul>")
                    inList = true
                }
                closeItem()
                append("<li>").append(inlineMarkdown(content))
                openItem = true
            }
            for (line in section.lines()) {
                val trimmed = line.trim()
                when {
                    trimmed.startsWith("### ") -> {
                        closeList(); flushPending()
                        append("<h3>").append(escapeHtml(trimmed.removePrefix("### ").trim())).append("</h3>")
                    }
                    trimmed.startsWith("- ") -> {
                        flushPending()
                        item(trimmed.removePrefix("- ").trim())
                    }
                    openItem && trimmed.isNotEmpty() && (line.firstOrNull()?.isWhitespace() == true) -> {
                        // Continuation line of the previous list item: append to it while still open.
                        append(' ').append(inlineMarkdown(trimmed))
                    }
                    trimmed.isEmpty() -> {
                        flushPending(); closeList()
                    }
                    else -> pending += " $trimmed"
                }
            }
            closeList(); flushPending()
        }
    }

    // Render the marked plugin-description block in README.md as the plugin <description> HTML.
    fun renderPluginDescription(readmeFile: java.io.File): String {
        if (!readmeFile.isFile) return ""
        val text = readmeFile.readText(Charsets.UTF_8)
        val startMarker = "<!-- plugin-description:start -->"
        val endMarker = "<!-- plugin-description:end -->"
        val start = text.indexOf(startMarker)
        if (start < 0) return ""
        val bodyStart = start + startMarker.length
        val end = text.indexOf(endMarker, bodyStart)
        if (end < 0) return ""
        val block = text.substring(bodyStart, end).trim()
        if (block.isEmpty()) return ""
        return renderMarkdownHtml(block)
    }

    // Render the matching CHANGELOG.md section as the plugin <change-notes> HTML.
    fun renderChangeNotes(changelogFile: java.io.File, versionTag: String): String {
        if (!changelogFile.isFile) return ""
        val text = changelogFile.readText(Charsets.UTF_8)
        val heading = Regex("""^## \[${Regex.escape(versionTag)}][^\n]*$""", RegexOption.MULTILINE)
        val match = heading.find(text) ?: return ""
        val start = match.range.first + match.value.length
        val nextHeading = Regex("""^## \[|^\[[^\]]+]: """, RegexOption.MULTILINE).find(text, start)
        val section = text.substring(start, nextHeading?.range?.first ?: text.length).trim()
        if (section.isEmpty()) return ""
        return renderMarkdownHtml(section)
    }
}

// Pull the matching CHANGELOG section so the packaged <change-notes> stay in sync with the release.
val changeNotesChangelogFile = rootProject.file("CHANGELOG.md")
val changeNotesVersion = version.toString().substringBefore('+')
val changeNotesProvider: Provider<String> = providers.provider {
    PluginDocs.renderChangeNotes(changeNotesChangelogFile, changeNotesVersion)
}

// Render the README plugin-description block so the packaged <description> stays in sync.
val descriptionReadmeFile = rootProject.file("README.md")
val descriptionProvider: Provider<String> = providers.provider {
    PluginDocs.renderPluginDescription(descriptionReadmeFile)
}

changelog {
    version.set(version.toString())
}

// Promote the current [Unreleased] changelog entries to the release version and prepend a new
// empty [Unreleased] section. Run by the Prepare Release workflow before tagging a release.
val updateChangelog = tasks.register("updateChangelog") {
    group = "publishing"
    description = "Promotes the [Unreleased] changelog entries to the current release version and adds a new [Unreleased] section"

    val releaseVersion = version.toString()
    val changelogFiles = listOf(
        layout.projectDirectory.file("CHANGELOG.md").asFile,
        layout.projectDirectory.file("CHANGELOG.zh-CN.md").asFile
    )

    doLast {
        val match = Regex("""^2\.(\d{4})\.(\d{2})(\d{2})$""").matchEntire(releaseVersion)
        val releaseDate = match?.let {
            runCatching {
                LocalDate.of(
                    it.groupValues[1].toInt(),
                    it.groupValues[2].toInt(),
                    it.groupValues[3].toInt()
                ).format(DateTimeFormatter.ISO_LOCAL_DATE)
            }.getOrNull()
        } ?: LocalDate.now(ZoneId.of("Asia/Shanghai")).format(DateTimeFormatter.ISO_LOCAL_DATE)

        for (file in changelogFiles) {
            if (!file.isFile) {
                throw GradleException("Changelog file does not exist: ${file.path}")
            }
            val original = file.readText(Charsets.UTF_8)
            val eol = if (original.contains("\r\n")) "\r\n" else "\n"
            val heading = Regex("""(?m)^##[ \t]+\[Unreleased][ \t]*$""").find(original)
                ?: throw GradleException("Missing [Unreleased] heading in ${file.name}")
            val nextHeading = Regex("""(?m)^##[ \t]+\[""").find(original, heading.range.last + 1)
            val bodyEnd = nextHeading?.range?.first ?: original.length
            val hasEntries = original.substring(heading.range.last + 1, bodyEnd).isNotBlank()
            val versionHeading = Regex("""(?m)^##[ \t]+\[${Regex.escape(releaseVersion)}](?:[ \t]+-.*)?[ \t]*$""")
                .containsMatchIn(original)

            if (!hasEntries) {
                logger.lifecycle("${file.name}: [Unreleased] is empty; nothing to promote")
                continue
            }
            if (versionHeading) {
                throw GradleException("${file.name}: [$releaseVersion] already exists; refusing to promote [Unreleased]")
            }

            val replacement = "## [Unreleased]$eol$eol## [$releaseVersion] - $releaseDate"
            val updated = original.substring(0, heading.range.first) +
                replacement +
                original.substring(heading.range.last + 1)
            file.writeText(updated, Charsets.UTF_8)
            logger.lifecycle("${file.name}: promoted [Unreleased] to [$releaseVersion] - $releaseDate")
        }
    }
}

// Write the current release changelog section into the source plugin.xml <change-notes> so the
// tagged source tree already contains the released notes.
val updatePluginXmlChangeNotes = tasks.register("updatePluginXmlChangeNotes") {
    group = "publishing"
    description = "Writes the current release changelog section into plugin.xml as <change-notes>"
    dependsOn(updateChangelog)

    val releaseVersion = version.toString().substringBefore('+')
    val changelogFile = layout.projectDirectory.file("CHANGELOG.md").asFile
    val pluginXmlFile = layout.projectDirectory.file("src/main/resources/META-INF/plugin.xml").asFile

    doLast {
        if (!changelogFile.isFile) {
            throw GradleException("Changelog file does not exist: ${changelogFile.path}")
        }
        if (!pluginXmlFile.isFile) {
            throw GradleException("Plugin descriptor does not exist: ${pluginXmlFile.path}")
        }
        val html = PluginDocs.renderChangeNotes(changelogFile, releaseVersion)
        if (html.isEmpty()) {
            throw GradleException("CHANGELOG.md has no [$releaseVersion] section with entries")
        }
        val original = pluginXmlFile.readText(Charsets.UTF_8)
        val eol = if (original.contains("\r\n")) "\r\n" else "\n"
        val block = "<change-notes><![CDATA[$eol$html$eol    ]]></change-notes>"
        val existing = Regex("""(?s)<change-notes>.*?</change-notes>""").find(original)
        val updated = if (existing != null) {
            original.substring(0, existing.range.first) + block + original.substring(existing.range.last + 1)
        } else {
            val descriptionEnd = Regex("""</description>""").find(original)
                ?: throw GradleException("plugin.xml has no </description> to insert <change-notes> after")
            val insertAt = descriptionEnd.range.last + 1
            original.substring(0, insertAt) + eol + eol + "    " + block + original.substring(insertAt)
        }
        if (updated != original) {
            pluginXmlFile.writeText(updated, Charsets.UTF_8)
            logger.lifecycle("plugin.xml: updated <change-notes> from CHANGELOG.md [$releaseVersion]")
        } else {
            logger.lifecycle("plugin.xml: <change-notes> already up to date for [$releaseVersion]")
        }
    }
}

// Write the README plugin-description block into the source plugin.xml <description> so the
// source tree and the packaged plugin.xml share one description.
val updatePluginXmlDescription = tasks.register("updatePluginXmlDescription") {
    group = "publishing"
    description = "Writes the README plugin-description block into plugin.xml as <description>"

    val readmeFile = layout.projectDirectory.file("README.md").asFile
    val pluginXmlFile = layout.projectDirectory.file("src/main/resources/META-INF/plugin.xml").asFile

    doLast {
        if (!readmeFile.isFile) {
            throw GradleException("README.md does not exist: ${readmeFile.path}")
        }
        if (!pluginXmlFile.isFile) {
            throw GradleException("Plugin descriptor does not exist: ${pluginXmlFile.path}")
        }
        val html = PluginDocs.renderPluginDescription(readmeFile)
        if (html.isEmpty()) {
            throw GradleException("README.md has no plugin-description block with content")
        }
        val original = pluginXmlFile.readText(Charsets.UTF_8)
        val eol = if (original.contains("\r\n")) "\r\n" else "\n"
        val block = "<description><![CDATA[$eol$html$eol    ]]></description>"
        val existing = Regex("""(?s)<description>.*?</description>""").find(original)
            ?: throw GradleException("plugin.xml has no <description> block")
        val updated = original.substring(0, existing.range.first) + block + original.substring(existing.range.last + 1)
        if (updated != original) {
            pluginXmlFile.writeText(updated, Charsets.UTF_8)
            logger.lifecycle("plugin.xml: updated <description> from README.md")
        } else {
            logger.lifecycle("plugin.xml: <description> already up to date with README.md")
        }
    }
}

// Resolve a local Android Studio installation:
// Discovers every local Android Studio installation: explicit overrides -> local.properties
// entries (all comma/line-separated paths) -> Toolbox state -> platform defaults.
fun findLocalAndroidStudios(): List<File> {
    val localProperties = Properties().apply {
        val localPropertiesFile = rootProject.file("local.properties")
        if (localPropertiesFile.isFile) localPropertiesFile.inputStream().use(::load)
    }
    val localPropertyPaths = buildList {
        localProperties.getProperty("androidStudioPaths")?.let { raw ->
            addAll(raw.split(',', ';').map { it.trim() }.filter { it.isNotEmpty() })
        }
        localProperties.getProperty("androidStudioPath")?.takeIf { it.isNotBlank() }?.let { add(it.trim()) }
    }
    val explicitPaths = buildList {
        providers.gradleProperty("androidStudioPath").orNull?.let { add(it.trim()) }
        providers.gradleProperty("androidStudioPaths").orNull?.let { raw ->
            addAll(raw.split(',', ';').map { it.trim() }.filter { it.isNotEmpty() })
        }
        providers.environmentVariable("ANDROID_STUDIO_HOME").orNull?.let { add(it.trim()) }
        addAll(localPropertyPaths)
    }.distinct()
    val explicitDirs = explicitPaths.map { path ->
        val dir = file(path)
        if (!dir.isDirectory) throw GradleException("Configured Android Studio path does not exist: ${dir.absolutePath}")
        dir
    }

    val osName = providers.systemProperty("os.name").get().lowercase()
    val userHome = File(providers.systemProperty("user.home").get())
    val localAppData = providers.environmentVariable("LOCALAPPDATA").orNull
    val candidates = mutableListOf<File>()

    val toolboxState = when {
        osName.contains("win") -> localAppData?.let { File(it, "JetBrains/Toolbox/state.json") }
        osName.contains("mac") -> File(userHome, "Library/Application Support/JetBrains/Toolbox/state.json")
        else -> File(userHome, ".local/share/JetBrains/Toolbox/state.json")
    }
    if (toolboxState != null && toolboxState.isFile) {
        runCatching {
            val tools = (JsonSlurper().parse(toolboxState) as? Map<*, *>)?.get("tools") as? List<*>
            tools?.filterIsInstance<Map<*, *>>()
                ?.filter { it["toolId"] == "AndroidStudio" }
                ?.mapNotNull { it["installLocation"] as? String }
                ?.mapTo(candidates) { File(it) }
        }
    }

    when {
        osName.contains("win") -> {
            candidates += File("C:/Program Files/Android/Android Studio")
            localAppData?.let { candidates += File(it, "Programs/Android Studio") }
        }
        osName.contains("mac") -> candidates += File("/Applications/Android Studio.app")
        else -> {
            candidates += File("/opt/android-studio")
            candidates += File(userHome, "android-studio")
            candidates += File("/snap/android-studio/current/android-studio")
        }
    }

    val discovered = candidates.filter { dir ->
        dir.isDirectory && (File(dir, "product-info.json").isFile || File(dir, "Contents/product-info.json").isFile)
    }
    return (explicitDirs + discovered).distinctBy { it.canonicalPath }
}

/** Preferred single local installation used as the compile/test platform. */
fun findLocalAndroidStudio(): File? = findLocalAndroidStudios().firstOrNull()

/** Versions of the Gradle-managed Android Studio dependency already present in the local cache. */
fun cachedGradleAndroidStudioVersions(): List<String> {
    val studioDir = File(
        gradle.gradleUserHomeDir,
        "caches/modules-2/files-2.1/com.google.android.studio/android-studio"
    )
    if (!studioDir.isDirectory) return emptyList()
    return studioDir.listFiles().orEmpty()
        .filter { dir -> dir.isDirectory && dir.walkTopDown().any { it.isFile } }
        .map { it.name }
        .sorted()
}

// Android Studio release used by CI via the IntelliJ Platform Gradle Plugin; local builds never download it.
val fallbackAndroidStudioVersion = "2026.2.3.7"
// CI environments always build against the pinned Gradle-managed Android Studio release;
// local machines require an installed local Android Studio and never download one.
val localAndroidStudio: File? = if (isCi) null else findLocalAndroidStudio()
val localAndroidStudios: List<File> = if (isCi) emptyList() else findLocalAndroidStudios()

// Local signing properties are ignored by Git; keys are stored outside the repository.
val signingProperties = Properties().apply {
    val localPropertiesFile = rootProject.file("local.properties")
    if (localPropertiesFile.isFile) localPropertiesFile.inputStream().use(::load)
}

// Read more: https://plugins.jetbrains.com/docs/intellij/tools-intellij-platform-gradle-plugin.html
dependencies {
    testImplementation(libs.junit)

    // IntelliJ Platform Gradle Plugin Dependencies Extension - read more: https://plugins.jetbrains.com/docs/intellij/tools-intellij-platform-gradle-plugin-dependencies-extension.html
    intellijPlatform {
        // Merge submodule classes into the main plugin JAR (pluginComposedModule requires 2.7.0+); also provides the classpath the root module needs to compile.
        pluginComposedModule(implementation(project(":core")))
        pluginComposedModule(implementation(project(":domain")))
        pluginComposedModule(implementation(project(":adb")))
        pluginComposedModule(implementation(project(":ui")))

        if (isCi) {
            val cachedVersions = cachedGradleAndroidStudioVersions()
            val cachedFallback = fallbackAndroidStudioVersion in cachedVersions
            val cacheState = if (cachedFallback) {
                "cached in ${gradle.gradleUserHomeDir}/caches"
            } else {
                "not cached yet; will be downloaded by Gradle"
            }
            logger.lifecycle(
                "CI environment uses Gradle-managed Android Studio " +
                    "$fallbackAndroidStudioVersion ($cacheState); cached versions: " +
                    cachedVersions.joinToString().ifEmpty { "none" }
            )
            androidStudio(fallbackAndroidStudioVersion)
        } else {
            val localStudio = localAndroidStudio ?: throw GradleException(
                "No local Android Studio installation found. Local builds require an installed Android Studio " +
                    "(-PandroidStudioPath, ANDROID_STUDIO_HOME, local.properties androidStudioPath, " +
                    "JetBrains Toolbox or a default installation directory) and never download one."
            )
            logger.lifecycle("Local environment: using Android Studio installation: ${localStudio.absolutePath}")
            local(localStudio)
        }
        testFramework(TestFrameworkType.Platform)
        bundledPlugin("org.jetbrains.android")
        bundledPlugin("org.jetbrains.plugins.terminal")
        zipSigner("0.1.45")
        pluginVerifier("1.411")
    }
}

// Sync <change-notes> in the patched plugin.xml with the changelog section for the built version.
tasks.named<org.jetbrains.intellij.platform.gradle.tasks.PatchPluginXmlTask>("patchPluginXml") {
    changeNotes.set(changeNotesProvider.filter { it.isNotEmpty() })
    pluginDescription.set(descriptionProvider.filter { it.isNotEmpty() })
}

intellijPlatform {
    pluginConfiguration {
        ideaVersion {
            sinceBuild = "253.29346.138"
        }
    }
    pluginVerification {
        ides {
            // Verify against every locally installed Android Studio first; when none exists
            // (e.g. on CI) verify against the stable release instead of a hard-coded build.
            if (localAndroidStudios.isNotEmpty()) {
                localAndroidStudios.forEach { local(it) }
            } else {
                val cachedVersions = cachedGradleAndroidStudioVersions()
                val environment = if (isCi) {
                    "CI environment"
                } else {
                    "Local environment without Android Studio installation"
                }
                logger.lifecycle(
                    "$environment: verifyPlugin will use the recommended Android Studio release " +
                        "(Gradle-cached Android Studio versions: " +
                        cachedVersions.joinToString().ifEmpty { "none" } + ")"
                )
                recommended()
            }
        }
    }
    signing {
        // local.properties (developer machines) or Gradle properties from the environment (CI secrets).
        val privateKeyPath = signingProperties.getProperty("signing.privateKeyFile")
            ?: providers.gradleProperty("signing.privateKeyFile").orNull
            ?: providers.environmentVariable("SIGNING_PRIVATE_KEY_FILE").orNull
        val certificateChainPath = signingProperties.getProperty("signing.certificateChainFile")
            ?: providers.gradleProperty("signing.certificateChainFile").orNull
            ?: providers.environmentVariable("SIGNING_CERTIFICATE_CHAIN_FILE").orNull
        privateKeyPath?.let { privateKeyFile.set(file(it)) }
        certificateChainPath?.let { certificateChainFile.set(file(it)) }
    }
    publishing {
        // Marketplace permanent token: CI secret only, never stored in the repository.
        token = providers.environmentVariable("PUBLISH_TOKEN")
        // Non-default release channel, e.g. -PpublishChannel=eap; empty publishes to the default channel.
        channels = providers.gradleProperty("publishChannel").orNull
            ?.split(',')
            ?.map { it.trim() }
            ?.filter { it.isNotEmpty() }
            ?: emptyList()
    }
}

// Test the plugin in a sandbox IDE
tasks.named("runIde") {
    // Terminate any sandbox IDE left over from a previous run; otherwise the new instance
    // exits immediately because the sandbox config directory is still locked.
    // Values are captured eagerly so the closure stays configuration-cache compatible.
    val sandboxRoot = projectDir.resolve(".intellijPlatform/sandbox").invariantSeparatorsPath.lowercase()
    val buildLog = logger
    doFirst {
        if (System.getProperty("os.name").lowercase().contains("win")) {
            // ProcessHandle cannot read other processes' command lines on Windows, so query
            // them through PowerShell (pwsh) instead.
            val script = $$"""
                $procs = Get-CimInstance Win32_Process | Where-Object {
                    $_.Name -match '^(java|studio64)\.exe$' -and
                    $_.CommandLine -and
                    $_.CommandLine.Replace('\', '/').ToLower().Contains('$$sandboxRoot')
                }
                foreach ($p in $procs) {
                    Write-Output ("Stopping stale sandbox IDE PID " + $p.ProcessId)
                    Stop-Process -Id $p.ProcessId -Force -ErrorAction SilentlyContinue
                }
                Start-Sleep -Milliseconds 500
            """.trimIndent()
            val proc = ProcessBuilder("pwsh", "-NoProfile", "-NonInteractive", "-Command", script)
                .redirectErrorStream(true)
                .start()
            val output = proc.inputStream.bufferedReader().use { it.readText() }
            proc.waitFor(15, TimeUnit.SECONDS)
            if (output.isNotBlank()) buildLog.lifecycle(output.trim())
        }
    }
}

// Output the distributable plugin archive to ./build/output instead of build/distributions
tasks.named<Zip>("buildPlugin") {
    destinationDirectory.set(layout.buildDirectory.dir("output"))
}

// Compatibility verification and signing are restricted to CI environments; local builds compile
// and package the unsigned plugin ZIP against the installed local Android Studio.
val ciOnlyTaskNames = setOf(
    "verifyPlugin",
    "signPlugin",
    "verifyPluginSignature",
    "publishPlugin"
)

fun ciOnlyTaskRestriction(taskName: String): String =
    "Task '$taskName' verifies compatibility, handles plugin signing or publishes to the Marketplace and is restricted to CI environments " +
        "(CI=true or GITHUB_ACTIONS=true). Local builds can run compileKotlin, compileTestKotlin, test, " +
        "buildPlugin or runIde; configure the required environment and adjust build.gradle.kts locally " +
        "yourself if you really need to run it here."

if (!isCi) {
    val requestedCiOnlyTask = gradle.startParameter.taskNames
        .map { it.substringAfterLast(':') }
        .firstOrNull { it in ciOnlyTaskNames }
    if (requestedCiOnlyTask != null) {
        throw GradleException(ciOnlyTaskRestriction(requestedCiOnlyTask))
    }
}

tasks.configureEach {
    if (name in ciOnlyTaskNames) {
        val taskName = name
        val onCi = isCi
        doFirst {
            if (!onCi) {
                throw GradleException(ciOnlyTaskRestriction(taskName))
            }
        }
    }
}

// Compile against the lowest runtime shipped with the minimum supported platform:
// Android Studio 2025.3.1 (build 253) bundles JetBrains Runtime 21, so emitting
// Java 25 bytecode (the Gradle daemon toolchain) would fail with UnsupportedClassVersionError.
kotlin {
    jvmToolchain(21)
}
