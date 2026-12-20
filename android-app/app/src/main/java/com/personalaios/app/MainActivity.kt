package com.personalaios.app

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.mutableStateOf
import com.personalaios.app.enforcer.AppWatcherService
import com.personalaios.app.ui.OsApp
import com.personalaios.app.ui.theme.OsTheme

class MainActivity : ComponentActivity() {
    private val openProof = mutableStateOf(false)

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        handleIntent(intent)
        val container = (application as OsApplication).container
        setContent {
            OsTheme {
                OsApp(
                    container = container,
                    openProofRequest = openProof.value,
                    onProofRequestHandled = { openProof.value = false },
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleIntent(intent)
    }

    override fun onResume() {
        super.onResume()
        // The app is in the foreground here, so starting the foreground service is always allowed.
        AppWatcherService.start(this)
    }

    private fun handleIntent(intent: Intent?) {
        if (intent?.getBooleanExtra(EXTRA_OPEN_PROOF, false) == true) {
            openProof.value = true
            intent.removeExtra(EXTRA_OPEN_PROOF)
        }
    }

    companion object {
        const val EXTRA_OPEN_PROOF = "open_proof"
    }
}
