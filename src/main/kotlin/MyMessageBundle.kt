package com.gitalive

import com.gitalive.settings.AdbToolsSettings
import org.jetbrains.annotations.Nls
import org.jetbrains.annotations.PropertyKey
import java.text.MessageFormat
import java.util.Locale
import java.util.ResourceBundle

private val RUSSIAN: Locale = Locale.forLanguageTag("ru")

/** Maps a system language tag to the supported built-in locale, defaulting to English. */
internal fun localeForSystemLanguage(language: String?): Locale =
    when (language?.lowercase(Locale.ROOT)?.substringBefore('-')) {
        "zh" -> Locale.SIMPLIFIED_CHINESE
        "fr" -> Locale.FRENCH
        "ru" -> RUSSIAN
        else -> Locale.ENGLISH
    }

internal fun localeForLanguageCode(code: String): Locale = when (code) {
    AdbToolsSettings.LANGUAGE_ZH -> Locale.SIMPLIFIED_CHINESE
    AdbToolsSettings.LANGUAGE_FR -> Locale.FRENCH
    AdbToolsSettings.LANGUAGE_RU -> RUSSIAN
    else -> Locale.ENGLISH
}

private fun languageCodeForLocale(locale: Locale): String = when (locale) {
    Locale.SIMPLIFIED_CHINESE -> AdbToolsSettings.LANGUAGE_ZH
    Locale.FRENCH -> AdbToolsSettings.LANGUAGE_FR
    RUSSIAN -> AdbToolsSettings.LANGUAGE_RU
    else -> AdbToolsSettings.LANGUAGE_EN
}

/** Returns the built-in language matching the system locale, or English as the template base. */
internal fun systemTemplateLanguageCode(): String =
    languageCodeForLocale(localeForSystemLanguage(Locale.getDefault().language))

internal object MyMessageBundle {
    @Volatile
    private var currentLanguage: String? = null

    @Volatile
    private var currentBundle: ResourceBundle? = null

    private fun resolveLanguageCode(): String {
        val preference = runCatching { AdbToolsSettings.getInstance().languageCode }
            .getOrDefault(AdbToolsSettings.LANGUAGE_AUTO)
        return if (preference == AdbToolsSettings.LANGUAGE_AUTO) {
            languageCodeForLocale(localeForSystemLanguage(Locale.getDefault().language))
        } else preference
    }

    @Synchronized
    private fun bundle(): ResourceBundle {
        val code = resolveLanguageCode()
        currentBundle?.let { cached ->
            if (code == currentLanguage) return cached
        }
        val base = ResourceBundle.getBundle(
            BUNDLE,
            localeForLanguageCode(code),
            MyMessageBundle::class.java.classLoader,
            NO_FALLBACK_CONTROL
        )
        val combined = ExternalLanguageRegistry.overlayBundle(base, ExternalLanguageRegistry.loadBundle(code))
        currentLanguage = code
        currentBundle = combined
        return combined
    }

    /** Drops the cached bundle after the persisted language preference or imported files change. */
    @Synchronized
    fun refresh() {
        currentLanguage = null
        currentBundle = null
    }

    @JvmStatic
    fun message(
        key: @PropertyKey(resourceBundle = BUNDLE) String,
        vararg params: Any?
    ): @Nls String {
        val template = bundle().getString(key)
        return if (params.isEmpty()) template else MessageFormat.format(template, *params)
    }
}
