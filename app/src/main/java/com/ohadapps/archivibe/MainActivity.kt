package com.ohadapps.vibechitect

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.ui.graphics.Color
import com.ohadapps.vibechitect.ui.EditorScreen

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val demo = intent?.getBooleanExtra("demo", false) ?: false
        val dark = if (intent?.hasExtra("dark") == true) intent.getBooleanExtra("dark", false) else null
        val view = intent?.getStringExtra("view")
        val screen = intent?.getStringExtra("screen")
        setContent {
            MaterialTheme(
                colorScheme = lightColorScheme(
                    primary = Color(0xFF1B6FD1), onPrimary = Color.White,
                    secondary = Color(0xFF1B6FD1)
                )
            ) {
                EditorScreen(startDemo = demo, startDark = dark, startView = view, startScreen = screen)
            }
        }
    }
}
