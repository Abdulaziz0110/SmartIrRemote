package com.smartir.remote

import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import android.view.KeyEvent
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.smartir.remote.data.repo.AppSettings
import com.smartir.remote.data.repo.SettingsStore
import com.smartir.remote.ui.AppNav
import com.smartir.remote.ui.HardwareKeys
import com.smartir.remote.ui.Shortcuts
import com.smartir.remote.ui.theme.SmartIrTheme
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject

@AndroidEntryPoint
class MainActivity : AppCompatActivity() {
    @Inject lateinit var settings: SettingsStore
    private var openRemote by mutableLongStateOf(-1L)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        // After a rotation or a language change the old shortcut intent is still there: ignore it.
        if (savedInstanceState == null) openRemote = intent.getLongExtra(Shortcuts.EXTRA_REMOTE, -1L)
        setContent {
            val s by settings.settings.collectAsStateWithLifecycle(AppSettings())
            val dark = when (s.theme) { 1 -> false; 2 -> true; else -> isSystemInDarkTheme() }
            DisposableEffect(dark) {
                // icons of the system bars follow the theme chosen in the app, not the system theme
                val style = SystemBarStyle.auto(Color.TRANSPARENT, Color.TRANSPARENT) { dark }
                enableEdgeToEdge(style, style)
                onDispose {}
            }
            SmartIrTheme(dark) { AppNav(openRemote) { openRemote = -1L } }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        openRemote = intent.getLongExtra(Shortcuts.EXTRA_REMOTE, -1L)
    }

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        val handler = HardwareKeys.handler
        val volume = event.keyCode == KeyEvent.KEYCODE_VOLUME_UP || event.keyCode == KeyEvent.KEYCODE_VOLUME_DOWN
        if (handler != null && volume) {
            // ACTION_DOWN also fires for auto-repeat while the key is held
            if (event.action == KeyEvent.ACTION_DOWN) handler(event.keyCode, event.repeatCount == 0)
            return true
        }
        return super.dispatchKeyEvent(event)
    }
}
