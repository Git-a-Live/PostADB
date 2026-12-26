plugins {
    id("org.jetbrains.kotlin.jvm")
    id("org.jetbrains.intellij.platform.module")
}

dependencies {
    implementation(project(":core"))
    implementation(project(":domain"))

    intellijPlatform {
        // IdeTerminalLauncher depends on the IDE's bundled Terminal plugin API.
        bundledPlugin("org.jetbrains.plugins.terminal")
    }

    testImplementation(libs.junit)
    // Message resources (messages/*.properties) are packaged by the root plugin module; submodule tests mount the same directory to resolve the bundles.
    testRuntimeOnly(rootProject.files("src/main/resources"))
}

kotlin {
    jvmToolchain(21)
}
