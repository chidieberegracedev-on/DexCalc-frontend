package com.example

import android.content.Context
import android.content.res.Configuration
import androidx.appcompat.app.AppCompatDelegate
import androidx.test.core.app.ApplicationProvider
import com.example.util.LocaleHelper
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.util.Locale

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class LocaleSwitchingTest {

    private fun getLocalizedContext(baseContext: Context, languageTag: String): Context {
        val locale = LocaleHelper.getEffectiveLocale(languageTag)
        val config = Configuration(baseContext.resources.configuration)
        config.setLocale(locale)
        config.setLayoutDirection(locale)
        return baseContext.createConfigurationContext(config)
    }

    @Test
    fun testAllSupportedLanguagesResolution() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        
        // English
        val ctxEn = getLocalizedContext(context, "en")
        assertEquals("Language", ctxEn.getString(R.string.setting_language))
        
        // Portuguese
        val ctxPt = getLocalizedContext(context, "pt")
        assertEquals("Idioma", ctxPt.getString(R.string.setting_language))
        
        // Arabic
        val ctxAr = getLocalizedContext(context, "ar")
        assertEquals("اللغة", ctxAr.getString(R.string.setting_language))
        val arLocale = LocaleHelper.getEffectiveLocale("ar")
        assertTrue(LocaleHelper.isRtlLocale(arLocale))
        
        // Spanish
        val ctxEs = getLocalizedContext(context, "es")
        assertEquals("Idioma", ctxEs.getString(R.string.setting_language))
        
        // French
        val ctxFr = getLocalizedContext(context, "fr")
        assertEquals("Langue", ctxFr.getString(R.string.setting_language))
        
        // German
        val ctxDe = getLocalizedContext(context, "de")
        assertEquals("Sprache", ctxDe.getString(R.string.setting_language))
        
        // Chinese
        val ctxZh = getLocalizedContext(context, "zh")
        assertEquals("语言", ctxZh.getString(R.string.setting_language))
        
        // Korean
        val ctxKo = getLocalizedContext(context, "ko")
        assertEquals("언어", ctxKo.getString(R.string.setting_language))
        
        // Hindi
        val ctxHi = getLocalizedContext(context, "hi")
        assertEquals("भाषा", ctxHi.getString(R.string.setting_language))
    }
}

