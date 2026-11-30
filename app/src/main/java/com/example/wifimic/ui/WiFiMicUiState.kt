package com.example.wifimic.ui

import com.example.wifimic.data.StreamStatus

data class WiFiMicUiState(
    val targetIp: String = "",
    val targetPort: String = "50005",
    val status: StreamStatus = StreamStatus.IDLE,
    val packetsSent: Long = 0,
    val bytesSent: Long = 0,
    val errorMessage: String? = null,
    val isIpValid: Boolean = false,
    val ipValidationReason: String? = null,
    val isPortValid: Boolean = true,
    val portValidationReason: String? = null,
    val hasAudioPermission: Boolean = false,
    val hasNotificationPermission: Boolean = false,
    val startTimestampMs: Long = 0L
)
