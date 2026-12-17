package org.satark.satark_mobile

import android.Manifest
import android.app.*
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.*
import org.json.JSONObject
import java.util.UUID

/** One user-confirmed microphone clip. No recording starts from a call event. */
class CallCheckService : Service() {
    private val timer = Handler(Looper.getMainLooper())
    private val recorder = ReviewRecorder()
    private var unregister: (() -> Unit)? = null
    private var processing = false
    private val diagnostics = mutableMapOf<String, Any>()
    private var runId: String? = null
    private val prefs get() = getSharedPreferences("signal_debug", MODE_PRIVATE)

    companion object {
        private const val PROMPT = 3143
        private const val ACTIVE = 3144
        private const val RESULT = 3145
        private var pending: String? = null
        private var current: CallCheckService? = null
        private var recordingId: String? = null
        val busy get() = current != null

        private fun notification(context: Context, title: String, body: String): Notification.Builder {
            val manager = context.getSystemService(NotificationManager::class.java)
            if (Build.VERSION.SDK_INT >= 26) {
                manager.createNotificationChannel(NotificationChannel("call-checks","Call checks",NotificationManager.IMPORTANCE_HIGH))
            }
            @Suppress("DEPRECATION")
            val builder = if (Build.VERSION.SDK_INT >= 26) Notification.Builder(context,"call-checks") else Notification.Builder(context)
            return builder.setSmallIcon(android.R.drawable.ic_btn_speak_now).setContentTitle(title)
                .setContentText(body).setStyle(Notification.BigTextStyle().bigText(body))
                .setVisibility(Notification.VISIBILITY_PRIVATE)
        }

        fun offer(context: Context, id: UUID, cellular: Boolean) {
            val prefs = context.getSharedPreferences("signal_debug", MODE_PRIVATE)
            if (!prefs.getBoolean("monitoring",false) || !prefs.getBoolean("callChecks",false) ||
                Build.VERSION.SDK_INT < 31 || busy || ReviewShortcut.stopClip != null) return
            val key = id.toString()
            CallDiagnostics.clear()
            pending = key
            prefs.edit().putString("lastCallCheck","Waiting for consent. Tap the Satark recording notification after everyone agrees.").apply()
            val intent = Intent(context,CallCheckService::class.java).setAction(id.toString())
                .putExtra("cellular",cellular).putExtra("run",prefs.getString("runId",null))
                .putExtra("expires",SystemClock.elapsedRealtime()+90000)
            val start = PendingIntent.getForegroundService(context,0,intent,
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_ONE_SHOT)
            val body = "Only tap if everyone agrees. Up to 150s of mic audio goes to Sarvam. Gemini scores the transcript. High risk shares it with family."
            val prompt = notification(context,"Tap to record & check this call",body)
                .setContentIntent(start)
                .addAction(Notification.Action.Builder(null,"All agree · Record & check",start).build())
                .setTimeoutAfter(90000).build()
            context.getSystemService(NotificationManager::class.java).notify(PROMPT,prompt)
            Handler(Looper.getMainLooper()).postDelayed({ expire(context.applicationContext,key) },90000)
        }

        private fun expire(context: Context, key: String) {
            if (pending != key) return
            pending = null
            val manager = context.getSystemService(NotificationManager::class.java)
            manager.cancel(PROMPT)
            val message = "Recording never started. No transcript. Next time, tap the recording prompt after everyone agrees."
            context.getSharedPreferences("signal_debug", MODE_PRIVATE).edit().putString("lastCallCheck",message).apply()
            manager.notify(RESULT,notification(context,"Call not recorded",message).setAutoCancel(true).build())
        }

        fun ended(context: Context, id: UUID) {
            expire(context,id.toString())
            if (recordingId == id.toString()) current?.submit("WhatsApp notification removed")
        }

        fun cancel(context: Context) {
            pending = null
            context.getSystemService(NotificationManager::class.java).cancel(PROMPT)
            current?.stopSelf()
        }
    }

    override fun onBind(intent: Intent?) = null

    private fun enabled() = prefs.getBoolean("monitoring",false) && prefs.getBoolean("callChecks",false) &&
        prefs.getString("runId",null) == runId

    private fun action(label: String, name: String): Notification.Action {
        val intent = Intent(this,CallCheckService::class.java).setAction(name)
        val pendingIntent = PendingIntent.getService(this,0,intent,PendingIntent.FLAG_IMMUTABLE)
        return Notification.Action.Builder(null,label,pendingIntent).build()
    }

    private fun recordingNotice(muted: Boolean): Notification {
        val title = if (muted) "Android is muting Satark" else "Recording microphone"
        val body = if (muted) "Recording continues but speech may be missing. You can review a saved recording after the call."
            else "Automatic call check · 150 second limit"
        return notification(this,title,body).setOnlyAlertOnce(true)
            .addAction(action("Stop & analyse","finish")).addAction(action("Discard","discard"))
            .setOngoing(true).build()
    }

    private var muteShown = false
    private fun checkMute() {
        if (processing || current !== this || !enabled()) return
        val muted = recorder.stats.sustainedMute
        if (muted != muteShown) {
            muteShown = muted
            getSystemService(NotificationManager::class.java).notify(ACTIVE,recordingNotice(muted))
        }
        timer.postDelayed({ checkMute() },1000)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == "finish" && current === this) {
            submit("Stop & analyse tapped")
            return START_NOT_STICKY
        }
        if (intent?.action == "discard") {
            report("Recording discarded. No audio sent.")
            return START_NOT_STICKY
        }
        if (current != null) return START_NOT_STICKY
        runId = intent?.getStringExtra("run")
        if (intent == null || intent.action == null || intent.action != pending || !enabled() ||
            SystemClock.elapsedRealtime() > intent.getLongExtra("expires",0) || ReviewShortcut.stopClip != null) {
            stopSelf()
            return START_NOT_STICKY
        }
        current = this
        recordingId = pending
        pending = null
        getSystemService(NotificationManager::class.java).cancel(PROMPT)
        try {
            startForeground(ACTIVE,recordingNotice(false))
            if (intent.getBooleanExtra("cellular",false)) {
                check(Build.VERSION.SDK_INT >= 31 && checkSelfPermission(Manifest.permission.READ_PHONE_STATE) == PackageManager.PERMISSION_GRANTED)
                val state = CellularState(this) { status ->
                    if (status == "Cellular line idle" && current === this) submit("Cellular line idle")
                }
                state.start()
                unregister = { state.stop() }
            }
            diagnostics["source"] = if (intent.getBooleanExtra("cellular",false)) "Cellular" else "WhatsApp"
            recorder.start()
            checkMute()
            diagnostics["started"] = System.currentTimeMillis()
            prefs.edit().putString("lastCallCheck","Recording microphone. Waiting for call end.").apply()
            timer.postDelayed({ submit("150-second limit") },150000)
        } catch (_: Exception) {
            report("Microphone unavailable. Check permissions or use a consented recording.")
        }
        return START_NOT_STICKY
    }

    private fun submit(trigger: String) {
        if (processing || !enabled()) return
        val id = recordingId ?: return
        processing = true
        diagnostics["trigger"] = trigger
        diagnostics["stopped"] = System.currentTimeMillis()
        prefs.edit().putString("lastCallCheck","Checking audio and requesting a score.").apply()
        timer.removeCallbacksAndMessages(null)
        unregister?.invoke()
        unregister = null
        getSystemService(NotificationManager::class.java).notify(ACTIVE,
            notification(this,"Checking call","Checking microphone audio before upload.").setOngoing(true).build())
        kotlin.concurrent.thread(name="satark-call-check") {
            try {
                val clip = recorder.take(checkCallQuality = true)
                val credentials = DeviceCredentialStore.get(this) ?: error("Pairing unavailable")
                if (!enabled()) return@thread
                val body = JSONObject().put("callId",id).put("audio",clip)
                    .put("diagnostics",CallDiagnostics.enabled(this)).toString()
                val uploaded = System.currentTimeMillis()
                timer.post {
                    if (current === this && enabled()) {
                        diagnostics["submitted"] = uploaded
                        getSystemService(NotificationManager::class.java).notify(ACTIVE,
                            notification(this,"Checking call","Requesting transcription and scoring.").setOnlyAlertOnce(true).setOngoing(true).build())
                    }
                }
                val (code,response) = SignalDelivery.post(credentials,body,"call-clip")
                if (code !in 200..299) {
                    val partial = if (code == 502) runCatching { JSONObject(response) }.getOrNull() else null
                    timer.post {
                        if (current === this && enabled()) {
                            diagnostics["httpStatus"] = code
                            if (partial?.optString("status") == "unscored" && partial.has("preview")) {
                                readPreview(partial)
                                report("Transcribed, but AI scoring failed. No call alert issued.")
                            } else report(CallCheckResult.failure(code, recorder.stats.sawMute))
                        }
                    }
                    return@thread
                }
                val result = JSONObject(response)
                timer.post {
                    if (current === this && enabled()) {
                        readPreview(result)
                        diagnostics["httpStatus"] = code
                        if (result.getBoolean("warning")) {
                            val signal = UUID.nameUUIDFromBytes("call-review:$id".toByteArray()).toString()
                            SignalDelivery.reviewedCall(this,id.toString(),signal)
                            SignalDelivery.warn(this,result.getString("reason"),signal)
                        }
                        val caveat = if (recorder.stats.sawMute) "Mic muted during capture. Score covers returned text only. " else ""
                        report(caveat + result.getString("reason") + if (result.getBoolean("warning"))
                            " Summary and transcript available to active family contacts."
                            else " Below 60. No transcript shared.")
                    }
                }
            } catch (error: Exception) {
                val message = when (error) {
                    is NoCallAudio -> CallCheckResult.noAudio(recorder.stats.sawMute)
                    is java.io.IOException -> "Could not confirm the call check. Check USB and server connectivity."
                    else -> "Call check failed. Check phone pairing and microphone access."
                }
                timer.post {
                    if (current === this) report(message)
                }
            }
        }
    }

    private fun readPreview(result: JSONObject) {
        val preview = result.optJSONObject("preview") ?: return
        for (field in listOf("transcript","summary","transcriptionStarted","scoringStarted","scoringFinished")) {
            val value = preview.optString(field)
            if (value.isNotBlank()) diagnostics[field] = value
        }
    }

    private fun report(message: String) {
        if (enabled()) {
            if (CallDiagnostics.enabled(this) && (processing || "started" !in diagnostics)) {
                diagnostics.putAll(recorder.stats.snapshot())
                diagnostics["result"] = message
                CallDiagnostics.save(diagnostics)
            }
            prefs.edit().putString("lastCallCheck",message).apply()
            getSystemService(NotificationManager::class.java).notify(RESULT,
                notification(this,"Satark call check",message).setAutoCancel(true).build())
        }
        stopSelf()
    }

    override fun onDestroy() {
        timer.removeCallbacksAndMessages(null)
        unregister?.invoke()
        if (!processing) recorder.discard()
        if (current === this) {
            current = null
            recordingId = null
        }
        super.onDestroy()
    }
}
