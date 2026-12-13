package com.lokeachess.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import com.lokeachess.app.navigation.LokeachessNavHost
import com.lokeachess.core.designsystem.theme.LokeachessTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        val appContainer = (application as LokeachessApplication).appContainer

        setContent {
            LokeachessTheme {
                LokeachessNavHost(appContainer = appContainer)
            }
        }
    }
}
