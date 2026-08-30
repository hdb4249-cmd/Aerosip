package com.example

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.ui.Modifier
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.ui.MainViewModel
import com.example.ui.AeroSipApp
import com.example.ui.theme.MyApplicationTheme

class MainActivity : ComponentActivity() {
    private var mainViewModel: MainViewModel? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            val vm: MainViewModel = viewModel()
            mainViewModel = vm
            val systemTheme = androidx.compose.foundation.isSystemInDarkTheme()
            val isDarkTheme = when (vm.darkThemePreference) {
                "Dark" -> true
                "Light" -> false
                else -> systemTheme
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
    }
}
