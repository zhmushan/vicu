package com.zhmushan.vicu

import android.content.Intent
import android.content.res.Configuration
import android.content.res.Resources
import android.graphics.Color
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.zhmushan.vicu.core.designsystem.VicuTheme
import com.zhmushan.vicu.core.model.AppAppearanceMode
import com.zhmushan.vicu.core.model.AppLanguage
import com.zhmushan.vicu.navigation.VicuRootNavHost
import java.util.Locale

class MainActivity : ComponentActivity() {
    private val viewModel: VicuAppViewModel by viewModels {
        VicuAppViewModel.Factory((application as VicuApplication).container)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        handleIncomingIntent(intent)

        setContent {
            val uiState by viewModel.uiState.collectAsStateWithLifecycle()
            val isDark = when (uiState.appearanceMode) {
                AppAppearanceMode.SYSTEM -> isSystemInDarkTheme()
                AppAppearanceMode.LIGHT -> false
                AppAppearanceMode.DARK -> true
            }

            LaunchedEffect(isDark) {
                enableEdgeToEdge(
                    statusBarStyle = if (isDark) {
                        SystemBarStyle.dark(Color.TRANSPARENT)
                    } else {
                        SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT)
                    },
                    navigationBarStyle = if (isDark) {
                        SystemBarStyle.dark(Color.TRANSPARENT)
                    } else {
                        SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT)
                    },
                )
            }

            val context = LocalContext.current
            val localizedResources: Resources = remember(context, uiState.appLanguage) {
                val targetLocale = when (uiState.appLanguage) {
                    AppLanguage.SYSTEM -> null
                    AppLanguage.ENGLISH -> Locale.US
                    AppLanguage.SIMPLIFIED_CHINESE -> Locale.SIMPLIFIED_CHINESE
                }
                if (targetLocale == null) {
                    context.resources
                } else {
                    val config = Configuration(context.resources.configuration)
                    config.setLocale(targetLocale)
                    context.createConfigurationContext(config).resources
                }
            }

            VicuTheme(darkTheme = isDark) {
                VicuRootNavHost(
                    viewModel = viewModel,
                    uiState = uiState,
                    resources = localizedResources,
                )
            }
        }
    }

    override fun onStart() {
        super.onStart()
        viewModel.setForegroundActive(true)
    }

    override fun onStop() {
        viewModel.setForegroundActive(false)
        super.onStop()
    }

    override fun onResume() {
        super.onResume()
        val currentUri = intent?.dataString.orEmpty()
        if (!currentUri.startsWith("vicu://", ignoreCase = true)) {
            viewModel.onOAuthBrowserCancelled()
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleIncomingIntent(intent)
    }

    private fun handleIncomingIntent(intent: Intent?) {
        val data = intent?.data ?: return
        if (data.scheme.equals("vicu", ignoreCase = true)) {
            viewModel.handleDeepLinkUri(data.toString())
        }
    }
}
