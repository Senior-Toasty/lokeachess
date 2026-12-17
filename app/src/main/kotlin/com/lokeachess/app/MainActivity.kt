package com.lokeachess.app

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.lokeachess.app.data.BoardPalettes
import com.lokeachess.app.data.LocalAppPreferences
import com.lokeachess.app.data.LocalBoardPalettes
import com.lokeachess.app.data.toLokeTheme
import com.lokeachess.app.navigation.LokeachessNavHost
import com.lokeachess.app.ui.components.UpdateWhatsNewDialog
import com.lokeachess.core.designsystem.theme.LokeachessTheme

class MainActivity : ComponentActivity() {
    private val updateRepository
        get() = (application as LokeachessApplication).appContainer.updateRepository

    override fun onResume() {
        super.onResume()
        updateRepository.refreshInstallPermission()
        updateRepository.refreshNotificationSetting()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        val appContainer = (application as LokeachessApplication).appContainer

        setContent {
            val preferences by appContainer.themePreferences.state.collectAsStateWithLifecycle()
            val updateState by appContainer.updateRepository.state.collectAsStateWithLifecycle()
            var palettes by remember { mutableStateOf(BoardPalettes.builtIn) }
            val notificationPermission = rememberLauncherForActivityResult(
                ActivityResultContracts.RequestPermission(),
            ) { appContainer.updateRepository.refreshNotificationSetting() }

            LaunchedEffect(Unit) {
                appContainer.updateRepository.checkAutomatically()
            }
            LaunchedEffect(Unit) {
                if (Build.VERSION.SDK_INT >= 33 &&
                    ContextCompat.checkSelfPermission(
                        this@MainActivity,
                        Manifest.permission.POST_NOTIFICATIONS,
                    ) != PackageManager.PERMISSION_GRANTED
                ) {
                    notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
                }
            }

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
                    updateState.whatsNew?.let { whatsNew ->
                        UpdateWhatsNewDialog(
                            whatsNew = whatsNew,
                            onDismiss = appContainer.updateRepository::dismissWhatsNew,
                        )
                    }
                }
            }
        }
    }
}
