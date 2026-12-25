package com.gitalive.domain

import com.gitalive.MyMessageBundle

/**
 * Toggle-style `adb install` / `adb install-multiple` options shown as checkboxes.
 * [flag] is the token passed to adb; [labelKey] is the localized description.
 */
enum class InstallOption(val flag: String, val labelKey: String) {
    REINSTALL("-r", "adb.app.installOption.reinstall"),
    ALLOW_DOWNGRADE("-d", "adb.app.installOption.downgrade"),
    GRANT_PERMISSIONS("-g", "adb.app.installOption.grant"),
    TEST("-t", "adb.app.installOption.test"),
    GRANT_ALL_RUNTIME_PERMISSIONS("--grant-all-runtime-permissions", "adb.app.installOption.grantAllRuntime"),
    INSTANT("--instant", "adb.app.installOption.instant"),
    FORCE_SDK("--force-sdk", "adb.app.installOption.forceSdk"),
    STREAMING("--streaming", "adb.app.installOption.streaming");

    fun label(): String = MyMessageBundle.message(labelKey)
}
