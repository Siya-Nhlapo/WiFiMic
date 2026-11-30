package com.example.wifimic.ui

import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.wifimic.data.StreamStatus
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun WiFiMicScreen(
    uiState: WiFiMicUiState,
    onIpChanged: (String) -> Unit,
    onPortChanged: (String) -> Unit,
    onStartClicked: () -> Unit,
    onStopClicked: () -> Unit,
    onRequestPermissions: () -> Unit,
    onClearError: () -> Unit
) {
    val context = LocalContext.current

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = "WiFiMic Sender",
                        fontWeight = FontWeight.Bold
                    )
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.primaryContainer,
                    titleContentColor = MaterialTheme.colorScheme.onPrimaryContainer
                )
            )
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .padding(16.dp)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            // Permission Rationale Card
            if (!uiState.hasAudioPermission) {
                Card(
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.errorContainer
                    ),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                text = "⚠️",
                                fontSize = 20.sp
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = "Microphone Permission Required",
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onErrorContainer
                            )
                        }
                        Spacer(modifier = Modifier.height(8.dp))
                        Text(
                            text = "WiFiMic requires RECORD_AUDIO permission to capture audio and stream it over Wi-Fi.",
                            fontSize = 14.sp,
                            color = MaterialTheme.colorScheme.onErrorContainer
                        )
                        Spacer(modifier = Modifier.height(12.dp))
                        Row {
                            Button(onClick = onRequestPermissions) {
                                Text("Grant Permission")
                            }
                            Spacer(modifier = Modifier.width(8.dp))
                            TextButton(onClick = {
                                val intent = Intent(
                                    Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                                    Uri.fromParts("package", context.packageName, null)
                                )
                                context.startActivity(intent)
                            }) {
                                Text("Open Settings")
                            }
                        }
                    }
                }
            }

            // Error Banner
            if (uiState.errorMessage != null) {
                Card(
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.errorContainer
                    ),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Streaming Error",
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onErrorContainer
                            )
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(
                                text = uiState.errorMessage,
                                fontSize = 13.sp,
                                color = MaterialTheme.colorScheme.onErrorContainer
                            )
                        }
                        TextButton(onClick = onClearError) {
                            Text("Dismiss")
                        }
                    }
                }
            }

            // Target Configuration Card
            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.surfaceVariant
                )
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Text(
                        text = "Windows Receiver Target",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold
                    )
                    Spacer(modifier = Modifier.height(12.dp))

                    OutlinedTextField(
                        value = uiState.targetIp,
                        onValueChange = onIpChanged,
                        label = { Text("Windows IPv4 Address") },
                        placeholder = { Text("e.g. 192.168.1.100") },
                        isError = !uiState.isIpValid && uiState.targetIp.isNotEmpty(),
                        supportingText = {
                            if (!uiState.isIpValid && uiState.targetIp.isNotEmpty()) {
                                Text(uiState.ipValidationReason ?: "Invalid IPv4 address")
                            }
                        },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                        enabled = uiState.status == StreamStatus.IDLE || uiState.status == StreamStatus.ERROR
                    )

                    Spacer(modifier = Modifier.height(8.dp))

                    OutlinedTextField(
                        value = uiState.targetPort,
                        onValueChange = onPortChanged,
                        label = { Text("UDP Port") },
                        placeholder = { Text("50005") },
                        isError = !uiState.isPortValid && uiState.targetPort.isNotEmpty(),
                        supportingText = {
                            if (!uiState.isPortValid && uiState.targetPort.isNotEmpty()) {
                                Text(uiState.portValidationReason ?: "Port must be 1..65535")
                            }
                        },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                        enabled = uiState.status == StreamStatus.IDLE || uiState.status == StreamStatus.ERROR
                    )
                }
            }

            // Stream Controls & Active Status Card
            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.surface
                ),
                elevation = CardDefaults.cardElevation(defaultElevation = 2.dp)
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(20.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    // Status Badge
                    StatusBadge(status = uiState.status)

                    Spacer(modifier = Modifier.height(16.dp))

                    // Pulse indicator when streaming
                    if (uiState.status == StreamStatus.STREAMING) {
                        ActivePulseIndicator()
                        Spacer(modifier = Modifier.height(16.dp))
                    }

                    // Main Action Button
                    val isStreamingActive = uiState.status == StreamStatus.STREAMING
                    val isStarting = uiState.status == StreamStatus.STARTING
                    val canStart = uiState.isIpValid && uiState.isPortValid && uiState.hasAudioPermission

                    Button(
                        onClick = {
                            if (isStreamingActive) {
                                onStopClicked()
                            } else {
                                onStartClicked()
                            }
                        },
                        enabled = (canStart && uiState.status == StreamStatus.IDLE) ||
                                uiState.status == StreamStatus.ERROR ||
                                isStreamingActive,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = if (isStreamingActive) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(54.dp),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        if (isStarting) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(24.dp),
                                color = MaterialTheme.colorScheme.onPrimary,
                                strokeWidth = 2.dp
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("Starting...")
                        } else if (isStreamingActive) {
                            Text("⏹ ", fontSize = 16.sp)
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("STOP STREAMING", fontWeight = FontWeight.Bold)
                        } else {
                            Text("▶ ", fontSize = 16.sp)
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("START STREAMING", fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }

            // Diagnostics & Metrics Card
            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.surfaceVariant
                )
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Text(
                        text = "Stream Diagnostics",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold
                    )
                    Spacer(modifier = Modifier.height(12.dp))

                    DiagnosticRow("Packets Sent", "${uiState.packetsSent}")
                    DiagnosticRow("Data Transmitted", formatBytes(uiState.bytesSent))
                    DiagnosticRow("Audio Format", "44.1 kHz Mono PCM16")
                    DiagnosticRow("Packet Size", "1,048 Bytes (512 samples)")
                    DiagnosticRow("Expected Rate", "~86.13 packets/sec (~88.2 KB/s)")
                }
            }

            // ColorOS / OPPO Optimization Tips
            ColorOsTipsCard()
        }
    }
}

@Composable
private fun StatusBadge(status: StreamStatus) {
    val (backgroundColor, textColor, text) = when (status) {
        StreamStatus.IDLE -> Triple(Color(0xFFE0E0E0), Color(0xFF424242), "IDLE")
        StreamStatus.REQUESTING_PERMISSION -> Triple(Color(0xFFFFF9C4), Color(0xFFF57F17), "PERMISSION REQUIRED")
        StreamStatus.STARTING -> Triple(Color(0xFFBBDEFB), Color(0xFF0D47A1), "STARTING...")
        StreamStatus.STREAMING -> Triple(Color(0xFFC8E6C9), Color(0xFF1B5E20), "● STREAMING LIVE")
        StreamStatus.INTERRUPTED -> Triple(Color(0xFFFFE0B2), Color(0xFFE65100), "INTERRUPTED")
        StreamStatus.STOPPING -> Triple(Color(0xFFE0E0E0), Color(0xFF424242), "STOPPING...")
        StreamStatus.ERROR -> Triple(Color(0xFFFFCDD2), Color(0xFFB71C1C), "ERROR")
    }

    Surface(
        color = backgroundColor,
        shape = RoundedCornerShape(16.dp)
    ) {
        Text(
            text = text,
            color = textColor,
            fontWeight = FontWeight.Bold,
            fontSize = 13.sp,
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp)
        )
    }
}

@Composable
private fun ActivePulseIndicator() {
    val infiniteTransition = rememberInfiniteTransition(label = "pulse")
    val scale by infiniteTransition.animateFloat(
        initialValue = 0.8f,
        targetValue = 1.3f,
        animationSpec = infiniteRepeatable(
            animation = tween(800),
            repeatMode = RepeatMode.Reverse
        ),
        label = "scale"
    )

    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier.size(48.dp)
    ) {
        Box(
            modifier = Modifier
                .size(36.dp)
                .scale(scale)
                .clip(CircleShape)
                .background(Color(0x404CAF50))
        )
        Box(
            modifier = Modifier
                .size(20.dp)
                .clip(CircleShape)
                .background(Color(0xFF4CAF50))
        )
    }
}

@Composable
private fun DiagnosticRow(label: String, value: String) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp),
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(text = label, fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(
            text = value,
            fontSize = 13.sp,
            fontWeight = FontWeight.Medium,
            fontFamily = FontFamily.Monospace
        )
    }
}

@Composable
private fun ColorOsTipsCard() {
    var expanded by remember { mutableStateOf(false) }

    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surface
        )
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("ℹ️", fontSize = 18.sp)
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = "OPPO / ColorOS Background Tips",
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 14.sp
                    )
                }
                TextButton(onClick = { expanded = !expanded }) {
                    Text(if (expanded) "Hide" else "Show")
                }
            }

            AnimatedVisibility(visible = expanded) {
                Column(modifier = Modifier.padding(top = 8.dp)) {
                    Text(
                        text = "If streaming stops when the screen turns off on ColorOS devices:",
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Medium
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = "1. Go to App Info > Battery Usage > Allow background activity.\n" +
                                "2. Enable 'Auto-start' for WiFiMic in ColorOS Phone Manager if available.\n" +
                                "3. Lock WiFiMic in recent apps task list.\n" +
                                "4. Ensure phone and PC remain on the same 2.4/5GHz Wi-Fi network.",
                        fontSize = 12.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }
}

private fun formatBytes(bytes: Long): String {
    return when {
        bytes < 1024 -> "$bytes B"
        bytes < 1024 * 1024 -> String.format(Locale.US, "%.1f KB", bytes / 1024.0)
        else -> String.format(Locale.US, "%.2f MB", bytes / (1024.0 * 1024.0))
    }
}
