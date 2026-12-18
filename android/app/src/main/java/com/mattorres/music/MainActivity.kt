package com.mattorres.music

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.lifecycle.viewmodel.compose.viewModel
import com.mattorres.music.ui.MusicApp
import com.mattorres.music.ui.PlayerViewModel
import com.mattorres.music.ui.theme.MusicTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(0xFF030303.toInt()),
            navigationBarStyle = SystemBarStyle.dark(0xFF030303.toInt()),
        )
        setContent {
            MusicTheme {
                val model: PlayerViewModel = viewModel()
                MusicApp(model)
            }
        }
    }
}
