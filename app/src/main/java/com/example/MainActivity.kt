package com.example

import android.graphics.Color as AndroidColor
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Modifier
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.ui.AeroSipApp
import com.example.ui.MainViewModel
import com.example.ui.theme.MyApplicationTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import java.util.concurrent.atomic.AtomicBoolean

class MainActivity : ComponentActivity() {
    private var mainViewModel: MainViewModel? = null
    private var pendingCallAction: String? = null

    companion object {
        private val mobileAdsInitialized = AtomicBoolean(false)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
            setShowWhenLocked(true)
            setTurnScreenOn(true)
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            splashScreen.setOnExitAnimationListener { splashScreenView ->
                splashScreenView.remove()
            }
        }
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(AndroidColor.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(AndroidColor.TRANSPARENT)
        )
        handleCallActionIntent(intent)
        if (com.example.ui.components.AdSdkRuntimePolicy.shouldEnableLiveAdSdk(applicationContext) &&
            mobileAdsInitialized.compareAndSet(false, true)
        ) {
            lifecycleScope.launch(Dispatchers.IO) {
                try {
                    com.google.android.gms.ads.MobileAds.initialize(applicationContext) {}
                } catch (_: Throwable) {
                    mobileAdsInitialized.set(false)
                }
            }
        }
        setContent {
            val vm: MainViewModel = viewModel()
            mainViewModel = vm
            LaunchedEffect(vm) {
                when (pendingCallAction) {
                    com.example.voip.VoipForegroundService.ACTION_ANSWER_CALL -> vm.answerCall()
                    com.example.voip.VoipForegroundService.ACTION_DECLINE_CALL -> vm.rejectCall()
                    com.example.voip.VoipForegroundService.ACTION_END_CALL -> vm.endCall()
                }
                pendingCallAction = null
            }
            val systemTheme = isSystemInDarkTheme()
            val isDarkTheme = when (vm.darkThemePreference) {
                "Dark" -> true
                "Light" -> false
                else -> systemTheme
            }
            val useDarkSystemBars = isDarkTheme || vm.currentScreen == "Splash"
            LaunchedEffect(useDarkSystemBars) {
                val barStyle = if (useDarkSystemBars) {
                    SystemBarStyle.dark(AndroidColor.TRANSPARENT)
                } else {
                    SystemBarStyle.light(AndroidColor.TRANSPARENT, AndroidColor.TRANSPARENT)
                }
                enableEdgeToEdge(
                    statusBarStyle = barStyle,
                    navigationBarStyle = barStyle
                )
            }
            MyApplicationTheme(
                darkTheme = isDarkTheme,
                themeAccent = vm.selectedThemeAccent
            ) {
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = MaterialTheme.colorScheme.background
                ) {
                    AeroSipApp(viewModel = vm)
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        mainViewModel?.billingManager?.queryPurchasesAsync()
        mainViewModel?.refreshMissingPermissions(this)
    }

    override fun onNewIntent(intent: android.content.Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleCallActionIntent(intent)
    }

    override fun onDestroy() {
        mainViewModel = null
        super.onDestroy()
    }

    private fun handleCallActionIntent(intent: android.content.Intent?) {
        val action = intent?.getStringExtra("action") ?: intent?.action
        if (action == com.example.voip.VoipForegroundService.ACTION_ANSWER_CALL ||
            action == com.example.voip.VoipForegroundService.ACTION_DECLINE_CALL ||
            action == com.example.voip.VoipForegroundService.ACTION_END_CALL
        ) {
            val vm = mainViewModel
            if (vm != null) {
                when (action) {
                    com.example.voip.VoipForegroundService.ACTION_ANSWER_CALL -> vm.answerCall()
                    com.example.voip.VoipForegroundService.ACTION_DECLINE_CALL -> vm.rejectCall()
                    com.example.voip.VoipForegroundService.ACTION_END_CALL -> vm.endCall()
                }
            } else {
                pendingCallAction = action
            }
        }
    }
}
