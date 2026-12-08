package com.zhmushan.vicu

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.zhmushan.vicu.core.designsystem.VicuTheme

class MainActivity : ComponentActivity() {
    private var lastDeepLinkUri by mutableStateOf<String?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        captureDeepLink(intent)

        setContent {
            var appearanceChoice by mutableStateOf(AppearanceChoice.System)
            val isDark = when (appearanceChoice) {
                AppearanceChoice.System -> isSystemInDarkTheme()
                AppearanceChoice.Light -> false
                AppearanceChoice.Dark -> true
            }

            VicuTheme(darkTheme = isDark) {
                Phase0ShellScreen(
                    appearanceChoice = appearanceChoice,
                    onAppearanceChange = { appearanceChoice = it },
                    lastDeepLinkUri = lastDeepLinkUri,
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        captureDeepLink(intent)
    }

    private fun captureDeepLink(intent: Intent?) {
        val data = intent?.data ?: return
        if (data.scheme == "vicu") {
            lastDeepLinkUri = data.toString()
        }
    }
}
