plugins {
    id("org.jetbrains.kotlin.jvm")
    id("org.jetbrains.intellij.platform.module")
}

dependencies {
    implementation(project(":core"))

    testImplementation(libs.junit)
    // Message resources (messages/*.properties) are packaged by the root plugin module; submodule tests mount the same directory to resolve the bundles.
    testRuntimeOnly(rootProject.files("src/main/resources"))
}

kotlin {
    jvmToolchain(21)
}
