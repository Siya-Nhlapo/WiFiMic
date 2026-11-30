package com.example.wifimic.network

import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import java.util.concurrent.atomic.AtomicBoolean

class UdpAudioSender(
    targetIp: String,
    private val targetPort: Int = WiFiMicProtocol.DEFAULT_UDP_PORT
) {
    private val inetAddress: InetAddress = InetAddress.getByName(targetIp.trim())
    private var socket: DatagramSocket? = null
    private val isClosed = AtomicBoolean(false)

    @Volatile
    private var sequenceNumber: Long = 0L

    init {
        socket = DatagramSocket().apply {
            reuseAddress = true
        }
    }

    /**
     * Constructs header + PCM payload into [packetBuffer] and sends UDP datagram.
     */
    fun sendAudioPacket(pcmSamples: ShortArray, packetBuffer: ByteArray) {
        if (isClosed.get()) return

        val currentSeq = sequenceNumber
        WiFiMicProtocol.buildPacket(pcmSamples, currentSeq, packetBuffer)
        sequenceNumber = WiFiMicProtocol.nextSequence(currentSeq)

        val packet = DatagramPacket(
            packetBuffer,
            WiFiMicProtocol.DATAGRAM_BYTES,
            inetAddress,
            targetPort
        )

        val activeSocket = socket ?: return
        if (!activeSocket.isClosed) {
            activeSocket.send(packet)
        }
    }

    fun close() {
        if (isClosed.compareAndSet(false, true)) {
            try {
                socket?.close()
            } catch (_: Exception) {
            } finally {
                socket = null
            }
        }
    }
}
