package com.gitalive.domain

import com.gitalive.MyMessageBundle

/**
 * Toggle-style `input keyevent` options shown as checkboxes.
 * [flag] is the token passed to adb; [labelKey] is the localized description.
 */
enum class KeyEventOption(val flag: String, val labelKey: String) {
    LONG_PRESS("--longpress", "adb.remote.keyOption.longpress"),
    DOUBLE_TAP("--doubletap", "adb.remote.keyOption.doubletap"),
    ASYNC("--async", "adb.remote.keyOption.async");

    fun label(): String = MyMessageBundle.message(labelKey)
}
