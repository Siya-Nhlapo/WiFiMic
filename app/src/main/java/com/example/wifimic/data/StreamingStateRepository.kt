package com.example.wifimic.data

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

enum class StreamStatus {
    IDLE,
    REQUESTING_PERMISSION,
    STARTING,
    STREAMING,
    INTERRUPTED,
    STOPPING,
    ERROR
}

data class ServiceState(
    val status: StreamStatus = StreamStatus.IDLE,
    val targetIp: String = "",
    val targetPort: Int = 50005,
    val packetsSent: Long = 0,
    val bytesSent: Long = 0,
    val errorMessage: String? = null,
    val startTimestampMs: Long = 0L
)

object StreamingStateRepository {

    private val _serviceState = MutableStateFlow(ServiceState())
    val serviceState: StateFlow<ServiceState> = _serviceState.asStateFlow()

    fun updateStatus(status: StreamStatus, errorMessage: String? = null) {
        _serviceState.update { current ->
            current.copy(
                status = status,
                errorMessage = errorMessage ?: current.errorMessage
            )
        }
    }

    fun onStartStreaming(targetIp: String, targetPort: Int) {
        _serviceState.update {
            ServiceState(
                status = StreamStatus.STREAMING,
                targetIp = targetIp,
                targetPort = targetPort,
                packetsSent = 0,
                bytesSent = 0,
                errorMessage = null,
                startTimestampMs = System.currentTimeMillis()
            )
        }
    }

    fun incrementPacketsSent(packetBytes: Int = 1048) {
        _serviceState.update { current ->
            current.copy(
                packetsSent = current.packetsSent + 1,
                bytesSent = current.bytesSent + packetBytes
            )
        }
    }

    fun setError(message: String) {
        _serviceState.update { current ->
            current.copy(
                status = StreamStatus.ERROR,
                errorMessage = message
            )
        }
    }

    fun onStopStreaming() {
        _serviceState.update { current ->
            current.copy(
                status = StreamStatus.IDLE,
                errorMessage = null
            )
        }
    }
}
