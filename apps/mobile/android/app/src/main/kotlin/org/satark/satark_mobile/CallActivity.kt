package org.satark.satark_mobile

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import java.util.UUID

/** Call metadata only. Elapsed time is never treated as evidence of speech. */
internal object CallActivity {
    private val handler = Handler(Looper.getMainLooper())
    private val watches = mutableMapOf<UUID, Runnable>()
    private var stopCell: (() -> Unit)? = null

    fun resetCell() {
        PostCallShield.clear()
        stopCell?.invoke()
    }

    fun clear() {
        PostCallShield.clear()
        stopCell?.invoke()
        watches.values.forEach { handler.removeCallbacks(it) }
        watches.clear()
    }

    fun end(id: UUID) {
        watches.remove(id)?.let { handler.removeCallbacks(it) }
    }

    fun watch(context: Context, id: UUID, sender: UUID, cellular: Boolean) {
        val app = context.applicationContext
        val prefs = app.getSharedPreferences("signal_debug", Context.MODE_PRIVATE)
        val run = prefs.getString("runId",null) ?: return
        fun active() = prefs.getBoolean("monitoring",false) &&
            (prefs.getBoolean("cloudReview",false) || (cellular && PostCallShield.enabled(app,run))) &&
            prefs.getString("runId",null) == run
        if (!active()) return
        fun send(detail: String) {
            if (active() && prefs.getBoolean("cloudReview",false)) SignalDelivery.send(app,"call_state",if (cellular) "call_screening" else "notification_listener",
                if (cellular) "unknown" else "messaging",sender,detail=detail)
        }
        var started = SystemClock.elapsedRealtime()
        fun seconds() = (SystemClock.elapsedRealtime()-started)/1000
        fun track() {
            val tick = object : Runnable {
                override fun run() {
                    if (watches[id] !== this || !active() || seconds() >= 7200) { end(id); return }
                    send((if (cellular) "cell_" else "whatsapp_")+seconds())
                    handler.postDelayed(this,300000)
                }
            }
            watches[id] = tick
            handler.postDelayed(tick,60000)
        }
        if (!cellular) { track(); return }
        stopCell?.invoke()
        if (Build.VERSION.SDK_INT < 31 || app.checkSelfPermission(Manifest.permission.READ_PHONE_STATE) != PackageManager.PERMISSION_GRANTED) return
        var connected = false
        var stopped = false
        val state = CellularState(app) { status ->
            if (!stopped && active()) {
                if (status == "Cellular call active" && !connected) {
                    connected = true
                    started = SystemClock.elapsedRealtime()
                    send("connected")
                    track()
                } else if (status == "Cellular line idle") {
                    if (connected) {
                        send("ended_"+seconds())
                        PostCallShield.show(app,id,run)
                    }
                    stopCell?.invoke()
                }
            }
        }
        val timeout = Runnable { if (!stopped) stopCell?.invoke() }
        stopCell = {
            stopped = true
            handler.removeCallbacks(timeout)
            end(id)
            runCatching { state.stop() }
            stopCell = null
        }
        runCatching { state.start(); handler.postDelayed(timeout,7200000) }.onFailure { stopCell?.invoke() }
    }
}
