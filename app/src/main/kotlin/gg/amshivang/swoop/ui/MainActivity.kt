// Copyright 2026 Shivang Shukla (amshivang)
// SPDX-License-Identifier: Apache-2.0

package gg.amshivang.swoop.ui

import android.graphics.Color
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.core.view.WindowInsetsControllerCompat
import gg.amshivang.swoop.swoop
import gg.amshivang.swoop.ui.theme.LocalPalette
import gg.amshivang.swoop.ui.theme.SwoopTheme

/** The app's single activity: guided onboarding until essentials are met, then Home, Details, and Pairing. */
class MainActivity : ComponentActivity() {
    /** Bumped on every resume so screens re-read live setup state after a trip to Settings. */
    private val resumes = mutableIntStateOf(0)

    override fun attachBaseContext(newBase: android.content.Context) = super.attachBaseContext(Language.wrap(newBase))

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.auto(Color.TRANSPARENT, Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.auto(Color.TRANSPARENT, Color.TRANSPARENT),
        )
        super.onCreate(savedInstanceState)
        setContent {
            val dark = isSystemInDarkTheme()
            SideEffect {
                WindowInsetsControllerCompat(window, window.decorView).apply {
                    isAppearanceLightStatusBars = !dark
                    isAppearanceLightNavigationBars = !dark
                }
            }
            SwoopTheme(dark = dark) {
                Box(
                    Modifier
                        .fillMaxSize()
                        .background(LocalPalette.current.canvas)
                        .safeDrawingPadding(),
                ) {
                    Root(resumes.intValue)
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        resumes.intValue++
        swoop.status.appInFront.value = true
    }

    override fun onPause() {
        swoop.status.appInFront.value = false
        super.onPause()
    }
}

enum class Screen { SETUP, HOME, DETAILS, PAIRING }

@Composable
private fun Root(resumes: Int) {
    val context = LocalContext.current
    val holder = rememberSaveableStateHolder()
    val paired by context.swoop.pairing.paired.collectAsState()
    var refresh by remember { mutableIntStateOf(0) }
    val setup = remember(resumes, refresh) { SetupState.read(context) }.copy(paired = paired)
    var screen by rememberSaveable {
        mutableStateOf(if (setup.essentials && context.swoop.prefs.setupStep == null) Screen.HOME else Screen.SETUP)
    }
    var returnTo by rememberSaveable { mutableStateOf(Screen.HOME) }
    BackHandler(enabled = screen == Screen.DETAILS || screen == Screen.PAIRING) {
        screen = if (screen == Screen.PAIRING) returnTo else Screen.HOME
    }
    val openPair = {
        returnTo = screen
        screen = Screen.PAIRING
    }
    when (screen) {
        Screen.SETUP -> holder.SaveableStateProvider("guide") {
            Onboarding(
                resumes = resumes,
                onPair = openPair,
                onDone = {
                    context.swoop.prefs.setupStep = null
                    holder.removeState("guide")
                    refresh++
                    screen = Screen.HOME
                },
            )
        }
        Screen.HOME -> HomeScreen(
            setup = setup,
            onDetails = { screen = Screen.DETAILS },
            onSetup = { screen = Screen.SETUP },
            onPair = openPair,
        )
        Screen.DETAILS -> DetailsScreen(
            setup = setup,
            onBack = { screen = Screen.HOME },
            onPair = openPair,
            onSetup = { screen = Screen.SETUP },
        )
        Screen.PAIRING -> PairingScreen(onBack = { screen = returnTo })
    }
}
