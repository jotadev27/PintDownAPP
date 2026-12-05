package com.jotadev.pintdown.data.settings

import android.app.LocaleManager
import android.content.Context
import android.content.res.Configuration
import android.content.res.Resources
import android.os.Build
import android.os.LocaleList
import androidx.core.content.edit
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import java.util.Locale

/** Languages the app ships. English is what a fresh install shows, whatever the phone's language. */
enum class AppLanguage(val tag: String) {
    ENGLISH("en"),
    SPANISH("es");

    companion object {
        val DEFAULT = ENGLISH
        fun fromTag(tag: String?): AppLanguage? = entries.firstOrNull { it.tag == tag }
    }
}

/**
 * The app's own language, kept until the user picks another one.
 *
 * It is read synchronously because activities need it in attachBaseContext, before anything draws,
 * so it lives in SharedPreferences rather than DataStore. On Android 13+ the choice is also handed to
 * LocaleManager: it then shows in the system "App languages" page, and a change made there wins.
 * A change never restarts the activity: the UI switches in place (see ProvideAppLanguage).
 */
object AppLocale {
    private const val PREFS = "app_language"
    private const val KEY = "language"

    private val _changes = MutableStateFlow(0)

    /** Ticks every time [set] stores a new language, so the UI can switch without a restart. */
    val changes: StateFlow<Int> = _changes.asStateFlow()

    fun current(context: Context): AppLanguage {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val chosen = context.getSystemService(LocaleManager::class.java)?.applicationLocales
            if (chosen != null && !chosen.isEmpty) AppLanguage.fromTag(chosen[0].language)?.let { return it }
        }
        return AppLanguage.fromTag(prefs(context).getString(KEY, null)) ?: AppLanguage.DEFAULT
    }

    /**
     * Run once per process, before any screen. On the first start after an install the app is in
     * English whatever the phone's language, even when Android kept a per-app language from an
     * earlier install (Android 13+ "App languages"). It stays so until the user picks another one.
     */
    fun initialize(context: Context) {
        val prefs = prefs(context)
        if (prefs.contains(KEY)) return
        prefs.edit(commit = true) { putString(KEY, AppLanguage.DEFAULT.tag) }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            context.getSystemService(LocaleManager::class.java)?.applicationLocales =
                LocaleList.forLanguageTags(AppLanguage.DEFAULT.tag)
        }
    }

    /** Stores [language]; screens already showing switch to it in place. */
    fun set(context: Context, language: AppLanguage) {
        if (language == current(context)) return
        prefs(context).edit(commit = true) { putString(KEY, language.tag) }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            // MainActivity handles "locale" config changes itself, so this does not recreate it.
            context.getSystemService(LocaleManager::class.java)?.applicationLocales = LocaleList.forLanguageTags(language.tag)
        }
        _changes.update { it + 1 }
    }

    /** Configuration override for an activity: only the locale, everything else follows the device. */
    fun override(context: Context): Configuration =
        Configuration().apply { setLocales(LocaleList(locale(current(context)))) }

    /** [base] with the locale of [language]: same screen, density, font scale and theme. */
    fun configuration(base: Configuration, language: AppLanguage): Configuration =
        Configuration(base).apply {
            val locale = locale(language)
            setLocales(LocaleList(locale))
            setLayoutDirection(locale)
        }

    /** A context whose strings use the app language, for text built outside an activity (notifications). */
    fun localized(context: Context): Context {
        val config = Configuration(context.resources.configuration).apply { setLocales(LocaleList(locale(current(context)))) }
        return context.createConfigurationContext(config)
    }

    /** The language with the phone's region, so dates and numbers keep the local style (es-MX, en-GB…). */
    private fun locale(language: AppLanguage): Locale {
        val region = Resources.getSystem().configuration.locales[0].country
        val builder = Locale.Builder().setLanguage(language.tag)
        if (region.isNotEmpty()) runCatching { builder.setRegion(region) }
        return builder.build()
    }

    private fun prefs(context: Context) = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
}
