package com.jotadev.pintdown

import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.jotadev.pintdown.data.settings.AppLocale
import com.jotadev.pintdown.data.settings.SettingsRepository
import com.jotadev.pintdown.data.settings.ThemeMode
import com.jotadev.pintdown.data.share.SharedLinks
import com.jotadev.pintdown.ui.intro.LaunchIntro
import com.jotadev.pintdown.ui.locale.ProvideAppLanguage
import com.jotadev.pintdown.ui.navigation.PintDownNavigation
import com.jotadev.pintdown.ui.theme.PintDownTheme
import com.jotadev.pintdown.ui.theme.Pt
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject

@AndroidEntryPoint
class MainActivity : ComponentActivity() {
    @Inject lateinit var settings: SettingsRepository
    @Inject lateinit var sharedLinks: SharedLinks

    override fun attachBaseContext(newBase: Context) {
        super.attachBaseContext(newBase)
        // The app language (English unless the user picked another), not the phone's.
        applyOverrideConfiguration(AppLocale.override(newBase))
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (savedInstanceState == null) handleShare(intent)
        // Played on a fresh start only (not when Android restores the app), and not when the user
        // turned animations off in the system settings.
        val playIntro = savedInstanceState == null &&
            Settings.Global.getFloat(contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) > 0f

        setContent {
            var intro by rememberSaveable { mutableStateOf(playIntro) }
            val prefs by settings.settings.collectAsStateWithLifecycle()
            val dark = when (prefs.theme) {
                ThemeMode.SYSTEM -> isSystemInDarkTheme()
                ThemeMode.LIGHT -> false
                ThemeMode.DARK -> true
            }
            DisposableEffect(dark) {
                val style = if (dark) SystemBarStyle.dark(Color.TRANSPARENT)
                else SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT)
                enableEdgeToEdge(statusBarStyle = style, navigationBarStyle = style)
                onDispose { }
            }
            ProvideAppLanguage {
                PintDownTheme(prefs.theme) {
                    Box(Modifier.fillMaxSize().background(Pt.colors.paper)) {
                        // Home settles in (a slight zoom) as the intro fades away above it.
                        val reveal = animateFloatAsState(if (intro) 0f else 1f, tween(450, easing = FastOutSlowInEasing), label = "reveal")
                        Box(
                            Modifier
                                .fillMaxSize()
                                .graphicsLayer {
                                    val scale = 0.96f + 0.04f * reveal.value
                                    scaleX = scale
                                    scaleY = scale
                                }
                                .then(if (intro) Modifier.clearAndSetSemantics { } else Modifier),
                        ) {
                            PintDownNavigation()
                        }
                        AnimatedVisibility(intro, exit = fadeOut(tween(320)) + scaleOut(tween(320), targetScale = 1.06f)) {
                            LaunchIntro(onFinished = { intro = false })
                        }
                    }
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleShare(intent)
    }

    /** Text shared from another app is untrusted: only plain text, bounded, parsed like a paste. */
    private fun handleShare(intent: Intent?) {
        if (intent?.action != Intent.ACTION_SEND || intent.type != "text/plain") return
        sharedLinks.offer(intent.getStringExtra(Intent.EXTRA_TEXT))
    }
}
