package dev.ficreader

import android.content.Intent
import android.os.Bundle
import android.view.KeyEvent
import android.webkit.CookieManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.ficreader.data.Settings
import dev.ficreader.ui.AppRoot
import dev.ficreader.ui.theme.FicReaderTheme
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlin.concurrent.thread

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        if (savedInstanceState == null) handleIntent(intent)
        // Settings are read before the first frame (the file is small): otherwise the screen is first drawn
        // with the default theme and then immediately redrawn in full.
        val initial = runCatching { runBlocking { Graph.store.settings.first() } }.getOrDefault(Settings())
        setContent {
            val settings by Graph.store.settings.collectAsStateWithLifecycle(initialValue = initial)
            FicReaderTheme(settings) {
                AppRoot(settings)
            }
        }
    }

    override fun onStop() {
        super.onStop()
        // Save the cookies (login, Cloudflare check) to disk when the app goes to the background.
        thread { CookieManager.getInstance().flush() }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleIntent(intent)
    }

    private fun handleIntent(intent: Intent?) {
        val url = intent?.data?.toString() ?: return
        if (url.contains("ficbook.net/readfic/")) Graph.deepLink.value = url
    }

    override fun onKeyDown(keyCode: Int, event: KeyEvent?): Boolean {
        if (Graph.volumeKeysActive) {
            when (keyCode) {
                KeyEvent.KEYCODE_VOLUME_DOWN -> { Graph.volumeKeys.tryEmit(1); return true }
                KeyEvent.KEYCODE_VOLUME_UP -> { Graph.volumeKeys.tryEmit(-1); return true }
            }
        }
        return super.onKeyDown(keyCode, event)
    }
}
