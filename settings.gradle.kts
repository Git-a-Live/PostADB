import org.jetbrains.intellij.platform.gradle.extensions.intellijPlatform

rootProject.name = "ADBToolsWithGUI"

pluginManagement {
    val isCi = gradle.providers.environmentVariable("CI").orNull.equals("true", ignoreCase = true)
    repositories {
        if (isCi) {
            // GitHub-hosted runners reach the official repositories directly.
            gradlePluginPortal()
        } else {
            maven("https://maven.aliyun.com/repository/gradle-plugin")
            maven("https://maven.aliyun.com/repository/public")
            gradlePluginPortal()
        }
    }
    plugins {
        id("org.jetbrains.kotlin.jvm") version "2.4.0"
        id("org.jetbrains.changelog") version "2.5.0"
    }
}

plugins {
    id("org.gradle.toolchains.foojay-resolver-convention") version "1.0.0"
    id("org.jetbrains.intellij.platform.settings") version "2.20.1"
}

dependencyResolutionManagement {
    val isCi = gradle.providers.environmentVariable("CI").orNull.equals("true", ignoreCase = true)
    // Configure all projects' repositories
    repositories {
        if (isCi) {
            mavenCentral()
        } else {
            maven("https://maven.aliyun.com/repository/public")
            // Huawei Cloud mirrors the IntelliJ dependency artifacts that Aliyun public lacks
            // (e.g. java-compiler-ant-tasks for non-262 platform builds).
            maven("https://mirrors.huaweicloud.com/repository/maven") {
                content {
                    includeGroup("com.jetbrains.intellij.java")
                }
            }
        }

        // IntelliJ Platform Gradle Plugin Repositories Extension - read more: https://plugins.jetbrains.com/docs/intellij/tools-intellij-platform-gradle-plugin-repositories-extension.html
        // defaultRepositories() without snapshots(): the snapshots repository redirects to an unreachable CDN host
        // on this network and breaks resolution of dynamic versions (e.g. default testFramework()).
        intellijPlatform {
            localPlatformArtifacts()
            jetbrainsRuntime()
            jetbrainsIdeInstallers()
            androidStudioInstallers()
            releases()
            intellijDependencies()
            marketplace()
        }

        if (isCi) {
            // Fallback mirror for IntelliJ Java compiler artifacts when the official repository lags.
            maven("https://mirrors.huaweicloud.com/repository/maven") {
                content {
                    includeGroup("com.jetbrains.intellij.java")
                }
            }
        }
    }
}
