package org.satark.satark_mobile

import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.util.Base64
import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder

internal class NoCallAudio : IllegalArgumentException()

internal class ReviewRecorder {
    companion object {
        fun validateAudio(pcm: ByteArray) {
            if (pcm.size < 3200 || pcm.all { it.toInt() == 0 }) throw NoCallAudio()
        }

        private const val sampleRate = 16000
        private const val maxBytes = 150 * sampleRate * 2
    }
    @Volatile private var running = false
    private var worker: Thread? = null
    var stats = CaptureStats()
        private set
    private var samples = ByteArrayOutputStream()

    fun start() {
        check(worker == null)
        val minimum = AudioRecord.getMinBufferSize(sampleRate, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT)
        require(minimum > 0)
        val mic = AudioRecord(MediaRecorder.AudioSource.MIC, sampleRate, AudioFormat.CHANNEL_IN_MONO,
            AudioFormat.ENCODING_PCM_16BIT, maxOf(minimum,8192))
        try {
            mic.startRecording()
            check(mic.recordingState == AudioRecord.RECORDSTATE_RECORDING)
        } catch (error: Exception) {
            mic.release()
            throw error
        }
        samples = ByteArrayOutputStream()
        stats = CaptureStats()
        running = true
        worker = kotlin.concurrent.thread(name="satark-clip") {
            try {
                val buffer = ByteArray(2048)
                var nextCheck = 0
                var muted: Boolean? = null
                while (running && samples.size() < maxBytes) {
                    val n = mic.read(buffer,0, minOf(buffer.size,maxBytes-samples.size()))
                    if (n <= 0) break
                    if (samples.size() >= nextCheck && android.os.Build.VERSION.SDK_INT >= 29) {
                        nextCheck = samples.size() + 8000
                        muted = runCatching { mic.activeRecordingConfiguration?.isClientSilenced }.getOrNull()
                    }
                    stats.observe(buffer, n, muted)
                    samples.write(buffer,0,n)
                }
            } finally {
                mic.release()
            }
        }
    }

    fun finish() {
        running = false
        worker?.join(800)
        check(worker?.isAlive != true)
        worker = null
    }

    fun take(checkCallQuality: Boolean = false): String {
        finish()
        val pcm = samples.toByteArray()
        samples.reset()
        if (checkCallQuality && stats.mostlyMutedWithLittleSound) throw NoCallAudio()
        validateAudio(pcm)
        val wav = ByteBuffer.allocate(44+pcm.size).order(ByteOrder.LITTLE_ENDIAN)
        wav.put("RIFF".toByteArray()).putInt(36+pcm.size).put("WAVEfmt ".toByteArray())
            .putInt(16).putShort(1).putShort(1).putInt(sampleRate).putInt(sampleRate*2)
            .putShort(2).putShort(16).put("data".toByteArray()).putInt(pcm.size).put(pcm)
        return Base64.encodeToString(wav.array(),Base64.NO_WRAP)
    }

    fun discard() {
        finish()
        samples = ByteArrayOutputStream()
    }
}
