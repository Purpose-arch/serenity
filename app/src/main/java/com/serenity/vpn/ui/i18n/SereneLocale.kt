package com.serenity.vpn.ui.i18n

import android.content.Context
import android.content.res.Configuration
import android.content.res.Resources
import android.os.LocaleList
import androidx.activity.compose.LocalActivityResultRegistryOwner
import androidx.activity.compose.LocalOnBackPressedDispatcherOwner
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import com.serenity.vpn.core.model.AppLanguage
import java.io.File
import java.util.Locale

private const val LANG_FILE_NAME = "app_language.txt"
private val CYRILLIC_CODES = setOf("ru", "be", "uk", "kk")

/**
 * Resolves the effective [Locale] accurately across Android versions.
 * For [AppLanguage.AUTO], checks [Resources.getSystem] first so any previous
 * in-app locale override never masks the real OS language.
 */
fun resolveEffectiveLocale(language: AppLanguage, context: Context? = null): Locale = when (language) {
    AppLanguage.RU -> Locale("ru")
    AppLanguage.EN -> Locale.ENGLISH
    AppLanguage.AUTO -> {
        val sysLocales = Resources.getSystem().configuration.locales
        val candidates = buildList {
            for (i in 0 until sysLocales.size()) add(sysLocales.get(i).language.lowercase(Locale.ROOT))
            context?.resources?.configuration?.locales?.let { ctxLocales ->
                for (i in 0 until ctxLocales.size()) add(ctxLocales.get(i).language.lowercase(Locale.ROOT))
            }
            add(Locale.getDefault().language.lowercase(Locale.ROOT))
        }
        val first = candidates.firstOrNull { it.isNotBlank() } ?: "en"
        if (first in CYRILLIC_CODES) Locale("ru") else Locale.ENGLISH
    }
}

fun persistAppLanguage(context: Context, language: AppLanguage) {
    runCatching {
        val file = File(context.filesDir, LANG_FILE_NAME)
        val desired = language.name
        if (file.exists() && file.readText(Charsets.UTF_8).trim() == desired) {
            return@runCatching
        }
        file.writeText(desired, Charsets.UTF_8)
    }
}

fun readPersistedAppLanguage(context: Context): AppLanguage = runCatching {
    val file = File(context.filesDir, LANG_FILE_NAME)
    if (!file.exists()) return@runCatching AppLanguage.AUTO
    AppLanguage.valueOf(file.readText(Charsets.UTF_8).trim())
}.getOrDefault(AppLanguage.AUTO)

fun Context.localizedFor(language: AppLanguage = readPersistedAppLanguage(this)): Context {
    val locale = resolveEffectiveLocale(language, this)
    val config = Configuration(resources.configuration)
    config.setLocale(locale)
    config.setLocales(LocaleList(locale))
    return createConfigurationContext(config)
}

fun wrapActivityBaseContext(base: Context): Context {
    val lang = readPersistedAppLanguage(base)
    val locale = resolveEffectiveLocale(lang, base)
    Locale.setDefault(locale)
    return base.localizedFor(lang)
}

@Composable
fun ProvideSereneLocale(
    language: AppLanguage,
    content: @Composable () -> Unit,
) {
    val baseContext = LocalContext.current
    val baseConfig = LocalConfiguration.current
    val locale = remember(language, baseContext, baseConfig) {
        resolveEffectiveLocale(language, baseContext)
    }

    // Keep JVM default locale in sync so helpers like Locale.getDisplayCountry / sorting match the UI.
    SideEffect {
        if (Locale.getDefault() != locale) {
            Locale.setDefault(locale)
        }
    }

    val (localizedContext, localizedConfig) = remember(baseContext, baseConfig, locale) {
        val cfg = Configuration(baseConfig)
        cfg.setLocale(locale)
        cfg.setLocales(LocaleList(locale))
        val ctx = baseContext.createConfigurationContext(cfg)
        ctx to cfg
    }

    val layoutDirection = if (localizedConfig.layoutDirection == android.view.View.LAYOUT_DIRECTION_RTL) {
        LayoutDirection.Rtl
    } else {
        LayoutDirection.Ltr
    }

    // Preserve Activity-scoped owners before replacing LocalContext with a ConfigurationContext.
    val activityResultOwner = LocalActivityResultRegistryOwner.current
    val onBackPressedOwner = LocalOnBackPressedDispatcherOwner.current
    val locals = buildList {
        add(LocalContext provides localizedContext)
        add(LocalConfiguration provides localizedConfig)
        add(LocalLayoutDirection provides layoutDirection)
        if (activityResultOwner != null) {
            add(LocalActivityResultRegistryOwner provides activityResultOwner)
        }
        if (onBackPressedOwner != null) {
            add(LocalOnBackPressedDispatcherOwner provides onBackPressedOwner)
        }
    }

    CompositionLocalProvider(
        values = locals.toTypedArray(),
        content = content,
    )
}
