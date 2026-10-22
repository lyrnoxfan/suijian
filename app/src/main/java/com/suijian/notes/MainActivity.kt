package com.suijian.notes

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.mutableStateOf
import com.suijian.notes.ui.Routes
import com.suijian.notes.ui.SuijianApp

class MainActivity : ComponentActivity() {

    private val shareIntent = mutableStateOf<Intent?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        shareIntent.value = extractShareIntent(intent)
        setContent {
            SuijianApp(
                container = (application as SuijianApplication).container,
                shareIntent = shareIntent.value,
                onShareIntentConsumed = { shareIntent.value = null },
            )
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        shareIntent.value = extractShareIntent(intent)
    }

    private fun extractShareIntent(intent: Intent?): Intent? =
        if (intent?.action == Intent.ACTION_SEND) intent else null
}
