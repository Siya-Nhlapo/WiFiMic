package com.example.wifimic.audio

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.net.wifi.WifiManager
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import com.example.wifimic.MainActivity
import com.example.wifimic.R
import com.example.wifimic.data.StreamStatus
import com.example.wifimic.data.StreamingStateRepository
import com.example.wifimic.network.UdpAudioSender
import com.example.wifimic.network.WiFiMicProtocol
import com.example.wifimic.validation.Ipv4Validator
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.util.concurrent.atomic.AtomicBoolean

class AudioStreamingService : Service() {

    companion object {
        const val ACTION_START_STREAMING = "com.example.wifimic.action.START_STREAMING"
        const val ACTION_STOP_STREAMING = "com.example.wifimic.action.STOP_STREAMING"
        const val EXTRA_TARGET_IP = "com.example.wifimic.extra.TARGET_IP"
        const val EXTRA_TARGET_PORT = "com.example.wifimic.extra.TARGET_PORT"

        private const val NOTIFICATION_CHANNEL_ID = "wifimic_streaming_channel"
        private const val NOTIFICATION_ID = 1001

        fun startService(context: Context, targetIp: String, targetPort: Int) {
            val intent = Intent(context, AudioStreamingService::class.java).apply {
                action = ACTION_START_STREAMING
                putExtra(EXTRA_TARGET_IP, targetIp)
                putExtra(EXTRA_TARGET_PORT, targetPort)
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                context.startForegroundService(intent)
            } else {
                context.startService(intent)
            }
        }

        fun stopService(context: Context) {
            val intent = Intent(context, AudioStreamingService::class.java).apply {
                action = ACTION_STOP_STREAMING
            }
            context.startService(intent)
        }
    }

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var streamingJob: Job? = null
    private val isStreaming = AtomicBoolean(false)

    private var captureEngine: AudioCaptureEngine? = null
    private var udpSender: UdpAudioSender? = null
    private var wifiLock: WifiManager.WifiLock? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        createNotificationChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_START_STREAMING -> {
                val ip = intent.getStringExtra(EXTRA_TARGET_IP) ?: ""
                val port = intent.getIntExtra(EXTRA_TARGET_PORT, WiFiMicProtocol.DEFAULT_UDP_PORT)
                startStreamingSession(ip, port)
            }
            ACTION_STOP_STREAMING -> {
                stopStreamingSession(userInitiated = true)
            }
        }
        return START_NOT_STICKY
    }

    private fun startStreamingSession(ip: String, port: Int) {
        val ipValidation = Ipv4Validator.validateIp(ip)
        if (ipValidation is Ipv4Validator.ValidationResult.Invalid) {
            StreamingStateRepository.setError(ipValidation.reason)
            stopSelf()
            return
        }

        val portValidation = Ipv4Validator.validatePort(port.toString())
        if (portValidation is Ipv4Validator.ValidationResult.Invalid) {
            StreamingStateRepository.setError(portValidation.reason)
            stopSelf()
            return
        }

        if (isStreaming.getAndSet(true)) {
            // Already streaming
            return
        }

        StreamingStateRepository.updateStatus(StreamStatus.STARTING)

        val notification = buildForegroundNotification(ip, port)
        startForegroundWithServiceType(notification)

        streamingJob = serviceScope.launch {
            acquireWifiLock()

            val engine = AudioCaptureEngine()
            captureEngine = engine

            val initResult = engine.startCapture()
            if (initResult is AudioCaptureEngine.CaptureResult.Error) {
                StreamingStateRepository.setError(initResult.message)
                stopStreamingSession(userInitiated = false)
                return@launch
            }

            val sender: UdpAudioSender
            try {
                sender = UdpAudioSender(ip, port)
                udpSender = sender
            } catch (e: Exception) {
                StreamingStateRepository.setError("UDP socket error: ${e.localizedMessage}")
                stopStreamingSession(userInitiated = false)
                return@launch
            }

            StreamingStateRepository.onStartStreaming(ip, port)

            val pcmBuffer = ShortArray(WiFiMicProtocol.SAMPLES_PER_PACKET)
            val datagramBuffer = ByteArray(WiFiMicProtocol.DATAGRAM_BYTES)

            try {
                while (isActive && isStreaming.get()) {
                    val readSuccess = engine.read512Samples(pcmBuffer)
                    if (!readSuccess) {
                        if (isStreaming.get()) {
                            StreamingStateRepository.setError("Microphone capture read failed or interrupted")
                        }
                        break
                    }

                    sender.sendAudioPacket(pcmBuffer, datagramBuffer)
                    StreamingStateRepository.incrementPacketsSent(WiFiMicProtocol.DATAGRAM_BYTES)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                StreamingStateRepository.setError("Streaming error: ${e.localizedMessage}")
            } finally {
                cleanupResources()
            }
        }
    }

    private fun stopStreamingSession(userInitiated: Boolean) {
        isStreaming.set(false)
        streamingJob?.cancel()
        cleanupResources()
        if (userInitiated) {
            StreamingStateRepository.onStopStreaming()
        }
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    private fun cleanupResources() {
        try {
            captureEngine?.stopAndRelease()
        } catch (_: Exception) {}
        captureEngine = null

        try {
            udpSender?.close()
        } catch (_: Exception) {}
        udpSender = null

        releaseWifiLock()
    }

    private fun acquireWifiLock() {
        try {
            val wifiManager = applicationContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager
            if (wifiManager != null) {
                val lockType = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    WifiManager.WIFI_MODE_FULL_LOW_LATENCY
                } else {
                    @Suppress("DEPRECATION")
                    WifiManager.WIFI_MODE_FULL_HIGH_PERF
                }
                wifiLock = wifiManager.createWifiLock(lockType, "WiFiMic:LowLatencyAudioLock").apply {
                    setReferenceCounted(false)
                    acquire()
                }
            }
        } catch (_: Exception) {}
    }

    private fun releaseWifiLock() {
        try {
            wifiLock?.let {
                if (it.isHeld) {
                    it.release()
                }
            }
        } catch (_: Exception) {}
        wifiLock = null
    }

    private fun startForegroundWithServiceType(notification: Notification) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                startForeground(
                    NOTIFICATION_ID,
                    notification,
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE
                )
            } else {
                startForeground(
                    NOTIFICATION_ID,
                    notification,
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE
                )
            }
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
    }

    private fun buildForegroundNotification(ip: String, port: Int): Notification {
        val stopIntent = Intent(this, AudioStreamingService::class.java).apply {
            action = ACTION_STOP_STREAMING
        }
        val stopPendingIntent = PendingIntent.getService(
            this,
            0,
            stopIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val activityIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP
        }
        val contentPendingIntent = PendingIntent.getActivity(
            this,
            0,
            activityIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        return NotificationCompat.Builder(this, NOTIFICATION_CHANNEL_ID)
            .setContentTitle("WiFiMic Active")
            .setContentText("Streaming microphone to $ip:$port")
            .setSmallIcon(R.drawable.ic_launcher_foreground)
            .setOngoing(true)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .setContentIntent(contentPendingIntent)
            .addAction(
                android.R.drawable.ic_media_pause,
                "STOP",
                stopPendingIntent
            )
            .build()
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                NOTIFICATION_CHANNEL_ID,
                "WiFiMic Streaming Service",
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "Notification for active microphone UDP audio streaming"
            }
            val notificationManager = getSystemService(NotificationManager::class.java)
            notificationManager?.createNotificationChannel(channel)
        }
    }

    override fun onDestroy() {
        stopStreamingSession(userInitiated = false)
        serviceScope.cancel()
        super.onDestroy()
    }
}
