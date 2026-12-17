package org.satark.satark_mobile

import android.content.Context
import android.content.pm.ApplicationInfo
import android.os.Handler
import android.os.Looper
import android.os.SystemClock

/** Only the latest debug preview, managed on the main thread. */
internal object CallDiagnostics {
    private val handler = Handler(Looper.getMainLooper())
    private var preview: Map<String, Any>? = null
    private var expires = 0L
    private val erase = Runnable { clear() }

    fun enabled(context: Context) =
        context.applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE != 0

    fun clear() {
        handler.removeCallbacks(erase)
        preview = null
    }

    fun save(data: Map<String, Any>) {
        clear()
        preview = data.toMap()
        expires = SystemClock.elapsedRealtime() + 900_000L
        handler.postDelayed(erase, 900_000L)
    }

    fun read(): Map<String, Any>? {
        val remaining = expires - SystemClock.elapsedRealtime()
        if (remaining <= 0) clear()
        return preview?.plus("remainingMs" to remaining)
    }
}

internal class CaptureStats {
    private var samples = 0
    private var muted = 0
    private var unmuted = 0
    private var mutedRun = 0
    private var soundSamples = 0
    private var frameEnergy = 0L

    @Volatile var sustainedMute = false
        private set
    val sawMute get() = muted > 0

    // PCM16 little-endian, mono at 16 kHz. Count 20 ms windows above roughly
    // -60 dBFS RMS. This measures signal, including noise, never speech identity.
    fun observe(pcm: ByteArray, bytes: Int, silenced: Boolean?) {
        val count = bytes / 2
        if (silenced == true) {
            muted += count
            mutedRun += count
        } else {
            mutedRun = 0
            if (silenced == false) unmuted += count
        }
        sustainedMute = mutedRun >= 3 * 16000
        for (i in 0 until count) {
            val value = (pcm[2*i].toInt() and 255) or (pcm[2*i+1].toInt() shl 8)
            frameEnergy += value.toLong() * value
            samples++
            if (samples % 320 == 0) {
                if (frameEnergy >= 320L * 33 * 33) soundSamples += 320
                frameEnergy = 0
            }
        }
    }

    // A short burst as Android releases the mic at hang-up can defeat a
    // simple nonzero-byte check. Keep short or quiet unmuted speech eligible.
    val mostlyMutedWithLittleSound get() =
        samples >= 3 * 16000 && muted * 10 >= samples * 9 && soundSamples < 8000

    fun snapshot(): Map<String, Any> = mapOf(
        "durationMs" to samples / 16,
        "mutedMs" to muted / 16,
        "unknownMs" to (samples - muted - unmuted) / 16,
        "soundMs" to soundSamples / 16,
        "muteStatus" to when {
            muted > 0 && muted == samples -> "Android reported muted throughout sampling"
            muted > 0 -> "Android muted part of the clip"
            unmuted > 0 -> "No Android mute detected"
            else -> "Android mute status unavailable"
        }
    )
}
