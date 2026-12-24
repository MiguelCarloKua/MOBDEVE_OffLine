package com.kua.miguel.mobdeve.s11.argamosakuamp

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.kua.miguel.mobdeve.s11.argamosakuamp.ui.OffLine
import com.kua.miguel.mobdeve.s11.argamosakuamp.ui.isDark
import kotlinx.coroutines.launch

/** The only screen Android knows about. It takes no data from other apps: the one extra action just opens "Add item". */
class MainActivity : ComponentActivity() {
    private val graph get() = (application as OffLineApp).graph

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        if (savedInstanceState == null) {
            if (!started) graph.scope.launch { graph.freshStart() }
            read(intent)
        }
        started = true
        setContent {
            val settings by graph.settings.settings.collectAsStateWithLifecycle(null)
            settings?.let { s ->
                val dark = isDark(s)
                LaunchedEffect(dark) {
                    val clear = android.graphics.Color.TRANSPARENT
                    val style = if (dark) SystemBarStyle.dark(clear) else SystemBarStyle.light(clear, android.graphics.Color.argb(110, 27, 31, 23))
                    enableEdgeToEdge(style, style)
                }
            }
            OffLine(graph)
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        read(intent)
    }

    override fun onStart() {
        super.onStart()
        graph.launch { graph.sync() }
    }

    private fun read(intent: Intent?) {
        if (intent?.action == ACTION_ADD) graph.openAdd.value = true
    }

    companion object {
        const val ACTION_ADD = "com.kua.miguel.mobdeve.s11.argamosakuamp.ADD_ITEM"
        /** False until the app's process has shown a screen once. */
        private var started = false
    }
}
