package com.finanskokpit

import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import android.os.SystemClock
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import com.finanskokpit.ui.KokpitRoot
import com.finanskokpit.ui.MainViewModel
import com.finanskokpit.ui.Screen
import com.finanskokpit.ui.theme.KokpitTheme

class MainActivity : ComponentActivity() {
    private val vm: MainViewModel by viewModels { MainViewModel.Factory }

    override fun onCreate(savedInstanceState: Bundle?) {
        val splash = installSplashScreen()
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT),
        )
        val start = SystemClock.elapsedRealtime()
        splash.setKeepOnScreenCondition { !vm.isReady.value && SystemClock.elapsedRealtime() - start < 2000 }
        handleIntent(intent)
        setContent {
            KokpitTheme {
                KokpitRoot(vm)
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleIntent(intent)
    }

    override fun onResume() {
        super.onResume()
        vm.onResume()
    }

    private fun handleIntent(intent: Intent?) {
        intent ?: return
        intent.getStringExtra(EXTRA_SCREEN)?.let { name ->
            Screen.entries.firstOrNull { it.route == name }?.let { vm.navigate(it) }
        }
        if (BuildConfig.DEBUG && intent.getBooleanExtra(EXTRA_DEMO, false)) {
            vm.loadDemo(silentIfPresent = true)
        }
    }

    companion object {
        const val EXTRA_SCREEN = "screen"
        const val EXTRA_DEMO = "demo"
    }
}
