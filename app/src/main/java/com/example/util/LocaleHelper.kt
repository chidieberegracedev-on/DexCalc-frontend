package com.example.util

import android.app.LocaleManager
import android.content.Context
import android.content.res.Resources
import android.os.Build
import android.os.LocaleList
import android.text.TextUtils
import android.view.View
import androidx.appcompat.app.AppCompatDelegate
import androidx.core.os.LocaleListCompat
import java.util.Locale

data class LanguageOption(
    val code: String,          // e.g. "system", "en", "es", "fr", "pt", "de", "ar"
    val nativeName: String,    // e.g. "English", "Español", "Français", "Português", "Deutsch", "العربية"
    val englishName: String    // e.g. "English", "Spanish", "French", "Portuguese", "German", "Arabic"
)

object LocaleHelper {

    /**
     * Supported and 100% verified localized languages with comprehensive translations.
     */
    val SUPPORTED_LANGUAGES = listOf(
        LanguageOption("system", "System Default", "System Default"),
        LanguageOption("en", "English", "English"),
        LanguageOption("es", "Español", "Spanish"),
        LanguageOption("fr", "Français", "French"),
        LanguageOption("pt", "Português", "Portuguese"),
        LanguageOption("de", "Deutsch", "German"),
        LanguageOption("ar", "العربية", "Arabic"),
        LanguageOption("zh", "简体中文", "Chinese (Simplified)"),
        LanguageOption("ko", "한국어", "Korean"),
        LanguageOption("hi", "हिन्दी", "Hindi")
    )

    fun getLanguageByCode(code: String): LanguageOption {
        return SUPPORTED_LANGUAGES.find { it.code.equals(code, ignoreCase = true) }
            ?: SUPPORTED_LANGUAGES[0]
    }

    fun getCurrentLanguageTag(): String {
        return try {
            val appLocales = AppCompatDelegate.getApplicationLocales()
            if (!appLocales.isEmpty) {
                val tag = appLocales[0]?.toLanguageTag() ?: "system"
                if (tag.isBlank()) "system" else tag
            } else {
                "system"
            }
        } catch (_: Exception) {
            "system"
        }
    }

    /**
     * Resolves the effective Java/Android Locale given the stored language tag.
     */
    fun getEffectiveLocale(languageTag: String): Locale {
        return if (languageTag.isBlank() || languageTag.equals("system", ignoreCase = true)) {
            val systemLocales = Resources.getSystem().configuration.locales
            if (!systemLocales.isEmpty) systemLocales[0] else Locale.getDefault()
        } else {
            Locale.forLanguageTag(languageTag)
        }
    }

    /**
     * Determines whether the given locale is Right-to-Left (e.g. Arabic, Hebrew).
     */
    fun isRtlLocale(locale: Locale): Boolean {
        return locale.language.equals("ar", ignoreCase = true) ||
                locale.language.equals("he", ignoreCase = true) ||
                locale.language.equals("fa", ignoreCase = true) ||
                locale.language.equals("ur", ignoreCase = true) ||
                TextUtils.getLayoutDirectionFromLocale(locale) == View.LAYOUT_DIRECTION_RTL
    }

    /**
     * Applies the selected language across the application using AndroidX AppCompatDelegate.
     */
    fun applyLanguage(context: Context?, languageTag: String) {
        try {
            val localeList = if (languageTag == "system" || languageTag.isBlank()) {
                LocaleListCompat.getEmptyLocaleList()
            } else {
                LocaleListCompat.forLanguageTags(languageTag)
            }
            AppCompatDelegate.setApplicationLocales(localeList)
        } catch (_: Exception) {
            // Graceful fallback
        }
    }
    fun translateDynamic(context: Context, text: String): String {
        if (text.isBlank()) return text
        val resName = "dyn_" + text.lowercase()
            .replace(Regex("[^a-z0-9]"), "_")
            .replace(Regex("_+"), "_")
            .trim('_')
        val resId = context.resources.getIdentifier(resName, "string", context.packageName)
        if (resId != 0) {
            return context.getString(resId)
        }
        return text
    }
}
