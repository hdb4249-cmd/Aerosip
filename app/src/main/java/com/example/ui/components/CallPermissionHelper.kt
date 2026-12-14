package com.example.ui.components

import android.Manifest
import android.content.pm.PackageManager
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import com.example.ui.MainViewModel

/**
 * Returns a click handler that verifies RECORD_AUDIO runtime permission before
 * placing a VoIP call from Contacts, Favorites, Call Logs, or Hub Quick Redial.
 */
@Composable
fun rememberSafeCallLauncher(viewModel: MainViewModel): (String) -> Unit {
    val context = LocalContext.current
    var pendingNumber by remember { mutableStateOf<String?>(null) }

    val micPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        viewModel.refreshMissingPermissions(context)
        val numberToCall = pendingNumber
        pendingNumber = null
        if (granted && !numberToCall.isNullOrBlank()) {
            viewModel.placeCall(numberToCall)
        } else if (!granted) {
            Toast.makeText(
                context,
                "Microphone permission is required to place VoIP calls.",
                Toast.LENGTH_SHORT
            ).show()
        }
    }

    return remember(viewModel, context) {
        { number: String ->
            val clean = number.trim()
            if (clean.isNotBlank()) {
                val micGranted = ContextCompat.checkSelfPermission(
                    context,
                    Manifest.permission.RECORD_AUDIO
                ) == PackageManager.PERMISSION_GRANTED
                if (micGranted) {
                    viewModel.placeCall(clean)
                } else {
                    pendingNumber = clean
                    try {
                        micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                    } catch (_: Throwable) {
                        pendingNumber = null
                        Toast.makeText(
                            context,
                            "Enable Microphone permission in app settings to place VoIP calls.",
                            Toast.LENGTH_SHORT
                        ).show()
                    }
                }
            }
        }
    }
}
