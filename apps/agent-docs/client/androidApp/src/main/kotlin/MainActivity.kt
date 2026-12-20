package xyz.robinjoon.agentdocs.client

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.ui.Modifier

class MainActivity : ComponentActivity() {
    private val appLifecycle = AppLifecycle()

    private val loginBrowser = AndroidLoginBrowser { url ->
        startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)).addCategory(Intent.CATEGORY_BROWSABLE))
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        if (intent.action == Intent.ACTION_VIEW) setIntent(Intent(Intent.ACTION_MAIN))
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val directory = noBackupFilesDir.absolutePath
        setContent {
            Box(Modifier.safeDrawingPadding()) {
                App(directory, appLifecycle, loginBrowser)
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        if (intent.action != Intent.ACTION_VIEW) {
            super.onNewIntent(intent)
            return
        }
        super.onNewIntent(Intent(Intent.ACTION_MAIN))
        val fromHistory = intent.flags and Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY != 0
        loginBrowser.onCallback(if (fromHistory) null else intent.dataString)
    }

    override fun onResume() {
        super.onResume()
        loginBrowser.onBrowserReturn()
    }

    override fun onPause() {
        loginBrowser.onBrowserPause()
        appLifecycle.background()
        super.onPause()
    }
}
