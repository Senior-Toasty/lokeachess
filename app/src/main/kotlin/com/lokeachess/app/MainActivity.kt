package com.lokeachess.app

import android.os.Build
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.lokeachess.app.data.BoardPalettes
import com.lokeachess.app.data.LocalAppPreferences
import com.lokeachess.app.data.LocalBoardPalettes
import com.lokeachess.app.data.toLokeTheme
import com.lokeachess.app.navigation.LokeachessNavHost
import com.lokeachess.core.designsystem.theme.LokeachessTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        allowScreenCapture()
        enableEdgeToEdge()

        val appContainer = (application as LokeachessApplication).appContainer

        setContent {
            val preferences by appContainer.themePreferences.state.collectAsStateWithLifecycle()
            var palettes by remember { mutableStateOf(BoardPalettes.builtIn) }

            LaunchedEffect(Unit) {
                val loaded = appContainer.paletteLoader.load()
                if (loaded.isNotEmpty()) {
                    palettes = BoardPalettes.builtIn + BoardPalettes.fromThemePalettes(loaded)
                }
            }

            val boardPalette = BoardPalettes.resolve(preferences.boardPaletteId, palettes)
            val lokeTheme = preferences.toLokeTheme(boardPalette, isSystemInDarkTheme())

            LokeachessTheme(lokeTheme = lokeTheme) {
                CompositionLocalProvider(
                    LocalAppPreferences provides preferences,
                    LocalBoardPalettes provides palettes,
                ) {
                    LokeachessNavHost(appContainer = appContainer)
                }
            }
        }
    }

    private fun allowScreenCapture() {
        window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            setRecentsScreenshotEnabled(true)
        }
    }
}
