package com.example.i18n

import android.app.LocaleManager
import android.content.Context
import android.content.ContextWrapper
import android.content.res.Configuration
import android.content.res.Resources
import android.os.Build
import android.os.LocaleList
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import java.util.Locale

enum class AppLanguage(
    val code: String,
    val badge: String,
    val nativeName: String,
    val regionSubtitle: String,
    val isRtl: Boolean = false
) {
    SYSTEM(
        code = "system",
        badge = "OS",
        nativeName = "System Default",
        regionSubtitle = "Follow device language"
    ),
    ENGLISH(
        code = "en",
        badge = "EN",
        nativeName = "English",
        regionSubtitle = "Global / US / UK"
    ),
    INDONESIAN(
        code = "id",
        badge = "ID",
        nativeName = "Bahasa Indonesia",
        regionSubtitle = "Indonesia"
    ),
    MALAY(
        code = "ms",
        badge = "MS",
        nativeName = "Bahasa Melayu",
        regionSubtitle = "Malaysia / Brunei"
    ),
    SPANISH(
        code = "es",
        badge = "ES",
        nativeName = "Español",
        regionSubtitle = "España / Latinoamérica"
    ),
    FRENCH(
        code = "fr",
        badge = "FR",
        nativeName = "Français",
        regionSubtitle = "France / Francophonie"
    ),
    GERMAN(
        code = "de",
        badge = "DE",
        nativeName = "Deutsch",
        regionSubtitle = "Deutschland / Österreich / Schweiz"
    ),
    PORTUGUESE(
        code = "pt",
        badge = "PT",
        nativeName = "Português",
        regionSubtitle = "Brasil / Portugal"
    ),
    ARABIC(
        code = "ar",
        badge = "AR",
        nativeName = "العربية",
        regionSubtitle = "Arabic (RTL)",
        isRtl = true
    ),
    HINDI(
        code = "hi",
        badge = "HI",
        nativeName = "हिन्दी",
        regionSubtitle = "India"
    ),
    JAPANESE(
        code = "ja",
        badge = "JA",
        nativeName = "日本語",
        regionSubtitle = "Japan"
    ),
    KOREAN(
        code = "ko",
        badge = "KO",
        nativeName = "한국어",
        regionSubtitle = "South Korea"
    ),
    CHINESE_SIMPLIFIED(
        code = "zh-CN",
        badge = "ZH",
        nativeName = "简体中文",
        regionSubtitle = "China / Singapore"
    );

    fun toJavaLocale(): Locale {
        return when (this) {
            SYSTEM -> Resources.getSystem().configuration.locales.get(0) ?: Locale.ENGLISH
            CHINESE_SIMPLIFIED -> Locale.SIMPLIFIED_CHINESE
            INDONESIAN -> Locale("id", "ID")
            else -> Locale.forLanguageTag(code)
        }
    }

    companion object {
        fun fromCode(code: String?): AppLanguage {
            return entries.firstOrNull { it.code.equals(code, ignoreCase = true) } ?: SYSTEM
        }

        fun resolveIsRtl(language: AppLanguage): Boolean {
            if (language != SYSTEM) return language.isRtl
            val sysLocale = Resources.getSystem().configuration.locales.get(0) ?: Locale.ENGLISH
            return sysLocale.language.lowercase() in setOf("ar", "he", "iw", "fa", "ur")
        }

        fun resolveBadge(language: AppLanguage): String {
            if (language != SYSTEM) return language.badge
            val sysCode = (Resources.getSystem().configuration.locales.get(0)?.language ?: "en")
                .uppercase(Locale.US)
                .take(2)
            return sysCode.ifBlank { "EN" }
        }
    }
}

/**
 * Mengembalikan Context dengan Configuration & Locale spesifik agar stringResource()
 * dan context.getString() selalu mengikuti bahasa pilihan secara instan.
 */
fun Context.createLocalizedContext(language: AppLanguage): Context {
    val locale = language.toJavaLocale()
    val config = Configuration(resources.configuration)
    config.setLocale(locale)
    config.setLayoutDirection(locale)
    val localized = createConfigurationContext(config)
    return object : ContextWrapper(this) {
        override fun getResources(): Resources = localized.resources
        override fun getAssets() = localized.assets
    }
}

/**
 * Menyinkronkan LocaleManager native pada Android 13+ (API 33+) agar pengaturan bahasa
 * per-aplikasi di sistem Android tetap selaras dengan pilihan di dalam FastPdf.
 */
fun Context.syncSystemAppLocale(language: AppLanguage) {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        runCatching {
            val lm = getSystemService(LocaleManager::class.java) ?: return
            lm.applicationLocales = if (language == AppLanguage.SYSTEM) {
                LocaleList.getEmptyLocaleList()
            } else {
                LocaleList.forLanguageTags(language.code)
            }
        }
    }
}

@Composable
fun ProvideAppLocale(
    language: AppLanguage,
    content: @Composable () -> Unit
) {
    val baseContext = LocalContext.current
    val baseConfig = LocalConfiguration.current

    val locale = remember(language) { language.toJavaLocale() }
    val localizedConfig = remember(baseConfig, locale) {
        Configuration(baseConfig).apply {
            setLocale(locale)
            setLayoutDirection(locale)
        }
    }
    val localizedContext = remember(baseContext, language) {
        baseContext.createLocalizedContext(language)
    }
    val layoutDirection = remember(language) {
        if (AppLanguage.resolveIsRtl(language)) LayoutDirection.Rtl else LayoutDirection.Ltr
    }

    CompositionLocalProvider(
        LocalContext provides localizedContext,
        LocalConfiguration provides localizedConfig,
        LocalLayoutDirection provides layoutDirection,
        content = content
    )
}
