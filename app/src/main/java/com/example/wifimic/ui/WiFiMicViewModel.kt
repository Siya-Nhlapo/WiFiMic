package com.example.wifimic.ui

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.wifimic.audio.AudioStreamingService
import com.example.wifimic.data.StreamingStateRepository
import com.example.wifimic.validation.Ipv4Validator
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.update

class WiFiMicViewModel : ViewModel() {

    private val _targetIp = MutableStateFlow("")
    private val _targetPort = MutableStateFlow("50005")
    private val _hasAudioPermission = MutableStateFlow(false)
    private val _hasNotificationPermission = MutableStateFlow(false)

    private val _uiState = MutableStateFlow(WiFiMicUiState())
    val uiState: StateFlow<WiFiMicUiState> = _uiState.asStateFlow()

    init {
        combine(
            _targetIp,
            _targetPort,
            _hasAudioPermission,
            _hasNotificationPermission,
            StreamingStateRepository.serviceState
        ) { ip, port, hasAudio, hasNotif, serviceState ->
            val ipValidation = Ipv4Validator.validateIp(ip)
            val isIpValid = ipValidation is Ipv4Validator.ValidationResult.Valid
            val ipReason = (ipValidation as? Ipv4Validator.ValidationResult.Invalid)?.reason

            val portValidation = Ipv4Validator.validatePort(port)
            val isPortValid = portValidation is Ipv4Validator.ValidationResult.Valid
            val portReason = (portValidation as? Ipv4Validator.ValidationResult.Invalid)?.reason

            WiFiMicUiState(
                targetIp = ip,
                targetPort = port,
                status = serviceState.status,
                packetsSent = serviceState.packetsSent,
                bytesSent = serviceState.bytesSent,
                errorMessage = serviceState.errorMessage,
                isIpValid = isIpValid,
                ipValidationReason = ipReason,
                isPortValid = isPortValid,
                portValidationReason = portReason,
                hasAudioPermission = hasAudio,
                hasNotificationPermission = hasNotif,
                startTimestampMs = serviceState.startTimestampMs
            )
        }.onEach { newState ->
            _uiState.value = newState
        }.launchIn(viewModelScope)
    }

    fun onTargetIpChanged(newIp: String) {
        _targetIp.value = newIp
    }

    fun onTargetPortChanged(newPort: String) {
        _targetPort.value = newPort
    }

    fun updatePermissions(hasAudio: Boolean, hasNotification: Boolean) {
        _hasAudioPermission.value = hasAudio
        _hasNotificationPermission.value = hasNotification
    }

    fun startStreaming(context: Context) {
        val currentState = _uiState.value
        if (!currentState.isIpValid || !currentState.isPortValid) return
        if (!currentState.hasAudioPermission) return

        val portInt = currentState.targetPort.toIntOrNull() ?: 50005
        AudioStreamingService.startService(context, currentState.targetIp, portInt)
    }

    fun stopStreaming(context: Context) {
        AudioStreamingService.stopService(context)
    }

    fun clearError() {
        StreamingStateRepository.updateStatus(_uiState.value.status, errorMessage = null)
    }
}
