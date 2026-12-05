package com.jotadev.pintdown.ui.locale

import android.content.Context
import android.content.ContextWrapper
import android.content.res.Configuration
import android.content.res.Resources
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import com.jotadev.pintdown.data.settings.AppLocale

/**
 * Gives everything below it the app language and switches it in place when the user picks another:
 * strings, plurals, dates and sizes recompose with the new language. Restarting the activity instead
 * would show a black frame between the two languages.
 */
@Composable
fun ProvideAppLanguage(content: @Composable () -> Unit) {
    val host = LocalContext.current
    val base = LocalConfiguration.current
    val changes by AppLocale.changes.collectAsState()
    // Also re-read on configuration changes: on Android 13+ the language can be changed from the
    // system "App languages" page while the app is open.
    val language = remember(base, changes) { AppLocale.current(host) }
    val configuration = remember(base, language) { AppLocale.configuration(base, language) }
    val context = remember(host, configuration) { LocalizedContext(host, configuration) }
    CompositionLocalProvider(
        LocalContext provides context,
        LocalConfiguration provides configuration,
        LocalResources provides context.resources,
        content = content,
    )
}

/**
 * The activity, but with resources in the app language. It stays a wrapper of the activity, so
 * starting activities, Hilt view models and system services keep working as before.
 */
private class LocalizedContext(host: Context, configuration: Configuration) : ContextWrapper(host) {
    private val localized: Resources = host.createConfigurationContext(configuration).resources
    override fun getResources(): Resources = localized
}
