package com.myform.ai

import android.content.Context
import android.content.Intent
import com.myform.ai.data.prefs.LocaleStore
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.myform.ai.data.prefs.AppSettings
import com.myform.ai.data.prefs.SettingsRepository
import com.myform.ai.ui.navigation.AppRoot
import com.myform.ai.ui.theme.MyFormTheme
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject

@AndroidEntryPoint
class MainActivity : ComponentActivity() {
    @Inject lateinit var settings: SettingsRepository

    /** Destination requested by a notification tap; consumed by the navigation host. */
    val pendingDestination = mutableStateOf<String?>(null)
    private var ready = false

    override fun attachBaseContext(newBase: Context) {
        super.attachBaseContext(LocaleStore.wrap(newBase))
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        val splash = installSplashScreen()
        super.onCreate(savedInstanceState)
        splash.setKeepOnScreenCondition { !ready }
        enableEdgeToEdge(statusBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT))
        pendingDestination.value = intent?.getStringExtra(EXTRA_DESTINATION)
        setContent {
            val s by settings.settings.collectAsStateWithLifecycle(initialValue = null as AppSettings?)
            val current = s ?: return@setContent
            ready = true
            MyFormTheme(current.themeMode) {
                AppRoot(settings = current, pendingDestination = pendingDestination)
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        intent.getStringExtra(EXTRA_DESTINATION)?.let { pendingDestination.value = it }
    }

    companion object {
        const val EXTRA_DESTINATION = "destination"
    }
}
