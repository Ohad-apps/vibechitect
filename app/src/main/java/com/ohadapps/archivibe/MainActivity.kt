package com.ohadapps.vibechitect

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import com.ohadapps.vibechitect.ui.EditorScreen

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val demo = intent?.getBooleanExtra("demo", false) ?: false
        val dark = if (intent?.hasExtra("dark") == true) intent.getBooleanExtra("dark", false) else null
        val view = intent?.getStringExtra("view")
        val screen = intent?.getStringExtra("screen")
        setContent { EditorScreen(startDemo = demo, startDark = dark, startView = view, startScreen = screen) }
    }
}
