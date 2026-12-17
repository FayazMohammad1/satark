package org.satark.satark_mobile

internal object CallCheckResult {
    fun noAudio(muted: Boolean) = if (muted)
        "Android muted Satark. Too little sound to check. No upload or score. Try a saved call recording."
    else "No usable microphone audio. No upload or score. Try a saved call recording."

    fun failure(code: Int, muted: Boolean = false) = when (code) {
        401, 403 -> "Call check refused. Check phone pairing."
        409 -> "Call event missing or expired. Check monitoring and USB forwarding."
        422 -> if (muted) "Android muted Satark during the call. No speech transcribed or scored. Try a saved recording."
            else "No usable speech returned. No score. Check a saved recording for audible speech."
        424 -> "Sarvam could not produce an English transcript. No call score or summary."
        502, 503, 504 -> "Transcription or scoring unavailable. Check server and provider status."
        else -> "Call check failed (HTTP $code). No score confirmed."
    }
}
