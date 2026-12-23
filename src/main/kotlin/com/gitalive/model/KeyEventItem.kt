package com.gitalive.model

data class KeyEventItem(val name: String, val code: Int) {
    val label: String get() = "$name ($code)"
}
