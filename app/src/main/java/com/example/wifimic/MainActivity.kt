package com.example.wifimic

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.runtime.getValue
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.wifimic.ui.WiFiMicScreen
import com.example.wifimic.ui.WiFiMicViewModel
import com.example.wifimic.ui.theme.WiFiMicTheme

class MainActivity : ComponentActivity() {

    private val viewModel: WiFiMicViewModel by viewModels()

    private val permissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { _ ->
        checkAndSyncPermissions()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        checkAndSyncPermissions()

        setContent {
            WiFiMicTheme {
                val uiState by viewModel.uiState.collectAsStateWithLifecycle()

                WiFiMicScreen(
                    uiState = uiState,
                    onIpChanged = { viewModel.onTargetIpChanged(it) },
                    onPortChanged = { viewModel.onTargetPortChanged(it) },
                    onStartClicked = { viewModel.startStreaming(this) },
                    onStopClicked = { viewModel.stopStreaming(this) },
                    onRequestPermissions = { requestPermissions() },
                    onClearError = { viewModel.clearError() }
                )
            }
        }
    }

    override fun onResume() {
        super.onResume()
        checkAndSyncPermissions()
    }

    private fun checkAndSyncPermissions() {
        val hasAudio = ContextCompat.checkSelfPermission(
            this,
            Manifest.permission.RECORD_AUDIO
        ) == PackageManager.PERMISSION_GRANTED

        val hasNotif = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ContextCompat.checkSelfPermission(
                this,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
        } else {
            true
        }

        viewModel.updatePermissions(hasAudio = hasAudio, hasNotification = hasNotif)
    }

    private fun requestPermissions() {
        val permissionsToRequest = mutableListOf<String>()

        if (ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            permissionsToRequest.add(Manifest.permission.RECORD_AUDIO)
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            if (ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
                permissionsToRequest.add(Manifest.permission.POST_NOTIFICATIONS)
            }
        }

        if (permissionsToRequest.isNotEmpty()) {
            permissionLauncher.launch(permissionsToRequest.toTypedArray())
        }
    }
}
