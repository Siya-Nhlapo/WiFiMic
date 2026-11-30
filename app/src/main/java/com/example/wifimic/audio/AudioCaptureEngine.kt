package com.example.wifimic.audio

import android.annotation.SuppressLint
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import com.example.wifimic.network.WiFiMicProtocol
import java.util.concurrent.atomic.AtomicBoolean

class AudioCaptureEngine {

    private var audioRecord: AudioRecord? = null
    private val isInitialized = AtomicBoolean(false)
    private val isCapturing = AtomicBoolean(false)

    sealed class CaptureResult {
        object Success : CaptureResult()
        data class Error(val message: String) : CaptureResult()
    }

    @SuppressLint("MissingPermission")
    fun startCapture(): CaptureResult {
        if (isInitialized.get()) return CaptureResult.Success

        val sampleRate = WiFiMicProtocol.SAMPLE_RATE
        val channelConfig = AudioFormat.CHANNEL_IN_MONO
        val audioFormat = AudioFormat.ENCODING_PCM_16BIT

        val minBufferSize = AudioRecord.getMinBufferSize(sampleRate, channelConfig, audioFormat)
        if (minBufferSize <= 0) {
            return CaptureResult.Error("Invalid AudioRecord minBufferSize: $minBufferSize")
        }

        val bufferSize = maxOf(minBufferSize, WiFiMicProtocol.SAMPLES_PER_PACKET * 2 * 4)

        try {
            val recorder = AudioRecord(
                MediaRecorder.AudioSource.VOICE_COMMUNICATION,
                sampleRate,
                channelConfig,
                audioFormat,
                bufferSize
            )

            if (recorder.state != AudioRecord.STATE_INITIALIZED) {
                recorder.release()
                return CaptureResult.Error("AudioRecord failed to initialize (STATE_UNINITIALIZED)")
            }

            recorder.startRecording()
            if (recorder.recordingState != AudioRecord.RECORDSTATE_RECORDING) {
                recorder.release()
                return CaptureResult.Error("AudioRecord failed to start recording")
            }

            audioRecord = recorder
            isInitialized.set(true)
            isCapturing.set(true)
            return CaptureResult.Success
        } catch (e: Exception) {
            return CaptureResult.Error("AudioRecord initialization exception: ${e.localizedMessage}")
        }
    }

    /**
     * Reads until exactly 512 samples are filled into [targetBuffer].
     * Returns true on success, false if capture was stopped or an unrecoverable error occurred.
     */
    fun read512Samples(targetBuffer: ShortArray): Boolean {
        require(targetBuffer.size == WiFiMicProtocol.SAMPLES_PER_PACKET) {
            "Target buffer must be exactly ${WiFiMicProtocol.SAMPLES_PER_PACKET} shorts"
        }

        val recorder = audioRecord ?: return false
        if (!isCapturing.get()) return false

        var samplesCollected = 0
        while (samplesCollected < WiFiMicProtocol.SAMPLES_PER_PACKET && isCapturing.get()) {
            val needed = WiFiMicProtocol.SAMPLES_PER_PACKET - samplesCollected
            val readCount = recorder.read(targetBuffer, samplesCollected, needed)

            if (readCount > 0) {
                samplesCollected += readCount
            } else if (readCount < 0) {
                // AudioRecord error constants
                when (readCount) {
                    AudioRecord.ERROR_INVALID_OPERATION -> return false
                    AudioRecord.ERROR_BAD_VALUE -> return false
                    AudioRecord.ERROR_DEAD_OBJECT -> return false
                    else -> return false
                }
            }
        }

        return samplesCollected == WiFiMicProtocol.SAMPLES_PER_PACKET
    }

    fun stopAndRelease() {
        if (isCapturing.compareAndSet(true, false) || isInitialized.compareAndSet(true, false)) {
            val recorder = audioRecord
            audioRecord = null
            try {
                if (recorder?.recordingState == AudioRecord.RECORDSTATE_RECORDING) {
                    recorder.stop()
                }
            } catch (_: Exception) {
            } finally {
                try {
                    recorder?.release()
                } catch (_: Exception) {
                }
            }
        }
    }
}
