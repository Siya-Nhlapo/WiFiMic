package com.example.wifimic.network

object WiFiMicProtocol {
    const val DEFAULT_UDP_PORT = 50005
    const val SAMPLE_RATE = 44100
    const val CHANNELS = 1
    const val BITS_PER_SAMPLE = 16
    const val SAMPLES_PER_PACKET = 512
    const val HEADER_BYTES = 24
    const val PCM_PAYLOAD_BYTES = 1024
    const val DATAGRAM_BYTES = 1048
    const val MAGIC_STRING = "WFM1"
    const val PROTOCOL_VERSION = 1

    private val MAGIC_BYTES = MAGIC_STRING.toByteArray(Charsets.US_ASCII)

    /**
     * Writes the 24-byte big-endian WFM1 header into [buffer] starting at offset 0.
     */
    fun writeHeader(buffer: ByteArray, sequence: Long) {
        require(buffer.size >= HEADER_BYTES) { "Buffer size must be at least $HEADER_BYTES bytes" }

        // Offset 0..3: Magic "WFM1"
        buffer[0] = MAGIC_BYTES[0]
        buffer[1] = MAGIC_BYTES[1]
        buffer[2] = MAGIC_BYTES[2]
        buffer[3] = MAGIC_BYTES[3]

        // Offset 4: Version (1)
        buffer[4] = PROTOCOL_VERSION.toByte()

        // Offset 5: Flags (0)
        buffer[5] = 0

        // Offset 6..7: Header length (24, big-endian)
        buffer[6] = 0x00
        buffer[7] = 0x18

        // Offset 8..11: Sequence (32-bit unsigned integer, big-endian)
        val seq = sequence and 0xFFFFFFFFL
        buffer[8] = ((seq shr 24) and 0xFF).toByte()
        buffer[9] = ((seq shr 16) and 0xFF).toByte()
        buffer[10] = ((seq shr 8) and 0xFF).toByte()
        buffer[11] = (seq and 0xFF).toByte()

        // Offset 12..15: Sample rate (44100 = 0x0000AC44, big-endian)
        buffer[12] = 0x00
        buffer[13] = 0x00
        buffer[14] = 0xAC.toByte()
        buffer[15] = 0x44

        // Offset 16..17: Channels (1 = 0x0001, big-endian)
        buffer[16] = 0x00
        buffer[17] = 0x01

        // Offset 18..19: Bits/sample (16 = 0x0010, big-endian)
        buffer[18] = 0x00
        buffer[19] = 0x10

        // Offset 20..21: Samples/packet (512 = 0x0200, big-endian)
        buffer[20] = 0x02
        buffer[21] = 0x00

        // Offset 22..23: Reserved (0 = 0x0000)
        buffer[22] = 0x00
        buffer[23] = 0x00
    }

    /**
     * Writes 512 PCM int16 [pcmSamples] as little-endian bytes into [buffer] starting at [offset].
     */
    fun writePayload(pcmSamples: ShortArray, buffer: ByteArray, offset: Int = HEADER_BYTES) {
        require(pcmSamples.size == SAMPLES_PER_PACKET) {
            "PCM samples array must contain exactly $SAMPLES_PER_PACKET samples"
        }
        require(buffer.size >= offset + PCM_PAYLOAD_BYTES) {
            "Buffer size must be at least ${offset + PCM_PAYLOAD_BYTES} bytes"
        }

        var writeIdx = offset
        for (i in 0 until SAMPLES_PER_PACKET) {
            val sample = pcmSamples[i].toInt()
            buffer[writeIdx++] = (sample and 0xFF).toByte()
            buffer[writeIdx++] = ((sample shr 8) and 0xFF).toByte()
        }
    }

    /**
     * Constructs a full 1,048-byte datagram into [targetBuffer].
     */
    fun buildPacket(pcmSamples: ShortArray, sequence: Long, targetBuffer: ByteArray) {
        require(targetBuffer.size >= DATAGRAM_BYTES) {
            "Target buffer size must be at least $DATAGRAM_BYTES bytes"
        }
        writeHeader(targetBuffer, sequence)
        writePayload(pcmSamples, targetBuffer, HEADER_BYTES)
    }

    /**
     * Increments sequence modulo 2^32.
     */
    fun nextSequence(currentSequence: Long): Long {
        return (currentSequence + 1L) and 0xFFFFFFFFL
    }
}
