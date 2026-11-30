package com.example.wifimic.network

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class WiFiMicProtocolTest {

    @Test
    fun `testHeaderBytesExactStructure`() {
        val buffer = ByteArray(WiFiMicProtocol.DATAGRAM_BYTES)
        val sequence = 42L
        WiFiMicProtocol.writeHeader(buffer, sequence)

        // Offset 0..3: Magic "WFM1"
        assertEquals('W'.code.toByte(), buffer[0])
        assertEquals('F'.code.toByte(), buffer[1])
        assertEquals('M'.code.toByte(), buffer[2])
        assertEquals('1'.code.toByte(), buffer[3])

        // Offset 4: Version 1
        assertEquals(1.toByte(), buffer[4])

        // Offset 5: Flags 0
        assertEquals(0.toByte(), buffer[5])

        // Offset 6..7: Header length 24 (0x00, 0x18)
        assertEquals(0.toByte(), buffer[6])
        assertEquals(24.toByte(), buffer[7])

        // Offset 8..11: Sequence 42 -> 0x00, 0x00, 0x00, 0x2A
        assertEquals(0.toByte(), buffer[8])
        assertEquals(0.toByte(), buffer[9])
        assertEquals(0.toByte(), buffer[10])
        assertEquals(42.toByte(), buffer[11])

        // Offset 12..15: Sample rate 44100 -> 0x00, 0x00, 0xAC, 0x44
        assertEquals(0.toByte(), buffer[12])
        assertEquals(0.toByte(), buffer[13])
        assertEquals(0xAC.toByte(), buffer[14])
        assertEquals(0x44.toByte(), buffer[15])

        // Offset 16..17: Channels 1 (0x00, 0x01)
        assertEquals(0.toByte(), buffer[16])
        assertEquals(1.toByte(), buffer[17])

        // Offset 18..19: Bits/sample 16 (0x00, 0x10)
        assertEquals(0.toByte(), buffer[18])
        assertEquals(16.toByte(), buffer[19])

        // Offset 20..21: Samples/packet 512 (0x02, 0x00)
        assertEquals(2.toByte(), buffer[20])
        assertEquals(0.toByte(), buffer[21])

        // Offset 22..23: Reserved 0 (0x00, 0x00)
        assertEquals(0.toByte(), buffer[22])
        assertEquals(0.toByte(), buffer[23])
    }

    @Test
    fun `testLittleEndianPcmPayloadSerialization`() {
        val pcm = ShortArray(512)
        pcm[0] = 0               // 0x0000 -> 0x00, 0x00
        pcm[1] = 1               // 0x0001 -> 0x01, 0x00
        pcm[2] = 256             // 0x0100 -> 0x00, 0x01
        pcm[3] = 32767           // 0x7FFF -> 0xFF, 0x7F
        pcm[4] = -32768          // 0x8000 -> 0x00, 0x80
        pcm[5] = -1              // 0xFFFF -> 0xFF, 0xFF

        val buffer = ByteArray(WiFiMicProtocol.DATAGRAM_BYTES)
        WiFiMicProtocol.writePayload(pcm, buffer, WiFiMicProtocol.HEADER_BYTES)

        // Sample 0 (offset 24..25)
        assertEquals(0.toByte(), buffer[24])
        assertEquals(0.toByte(), buffer[25])

        // Sample 1 (offset 26..27)
        assertEquals(1.toByte(), buffer[26])
        assertEquals(0.toByte(), buffer[27])

        // Sample 2 (offset 28..29)
        assertEquals(0.toByte(), buffer[28])
        assertEquals(1.toByte(), buffer[29])

        // Sample 3 (offset 30..31)
        assertEquals(0xFF.toByte(), buffer[30])
        assertEquals(0x7F.toByte(), buffer[31])

        // Sample 4 (offset 32..33)
        assertEquals(0x00.toByte(), buffer[32])
        assertEquals(0x80.toByte(), buffer[33])

        // Sample 5 (offset 34..35)
        assertEquals(0xFF.toByte(), buffer[34])
        assertEquals(0xFF.toByte(), buffer[35])
    }

    @Test
    fun `testSequenceIncrementAndWrap`() {
        var seq = 0L
        seq = WiFiMicProtocol.nextSequence(seq)
        assertEquals(1L, seq)

        seq = 0xFFFFFFFFL
        seq = WiFiMicProtocol.nextSequence(seq)
        assertEquals(0L, seq)
    }

    @Test
    fun `testFullDatagramLength`() {
        val pcm = ShortArray(512)
        val buffer = ByteArray(WiFiMicProtocol.DATAGRAM_BYTES)
        WiFiMicProtocol.buildPacket(pcm, 100L, buffer)
        assertEquals(1048, buffer.size)
    }
}
