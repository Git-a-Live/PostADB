plugins {
    id("org.jetbrains.kotlin.jvm")
    id("org.jetbrains.intellij.platform.module")
}

dependencies {
    testImplementation(libs.junit)
    // Message resources (messages/*.properties) are packaged by the root plugin module; submodule tests mount the same directory to resolve the bundles.
    testRuntimeOnly(rootProject.files("src/main/resources"))
}

// The target platform is declared by the root project (local Android Studio or the CI Gradle-managed version); submodules do not redeclare it.
kotlin {
    jvmToolchain(21)
}
