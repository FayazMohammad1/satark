package org.satark.satark_mobile

import android.app.AppOpsManager
import android.app.Service
import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
import android.content.Intent
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.Process

internal fun shouldResumeMonitoring(enabled: Boolean, running: Boolean, paired: Boolean,
    notifications: Boolean, usageOrListener: Boolean) = enabled && !running && paired && notifications && usageOrListener

class SatarkMonitoringService : Service() {
    private val handler = Handler(Looper.getMainLooper())
    private var lastPackage: String? = null
    private var lastQuery = System.currentTimeMillis()

    private val poll = object : Runnable {
        override fun run() {
            observeForegroundApp()
            handler.postDelayed(this, 2_000)
        }
    }

    override fun onCreate() {
        super.onCreate()
        startForeground(3140, SignalDelivery.ongoing(this))
        running = true
        handler.post(poll)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (!getSharedPreferences("signal_debug", MODE_PRIVATE).getBoolean("monitoring", false)) {
            stopSelf()
            return START_NOT_STICKY
        }
        return START_STICKY
    }

    private fun observeForegroundApp() {
        val appOps = getSystemService(APP_OPS_SERVICE) as AppOpsManager
        val mode = if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.Q) {
            appOps.unsafeCheckOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), packageName)
        } else {
            @Suppress("DEPRECATION")
            appOps.checkOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), packageName)
        }
        if (mode != AppOpsManager.MODE_ALLOWED) return
        val now = System.currentTimeMillis()
        val stats = getSystemService(USAGE_STATS_SERVICE) as UsageStatsManager
        val events = stats.queryEvents(lastQuery, now)
        val event = UsageEvents.Event()
        while (events.hasNextEvent()) {
            events.getNextEvent(event)
            if (event.eventType == UsageEvents.Event.MOVE_TO_FOREGROUND) {
                val app = event.packageName ?: continue
                if (app != lastPackage) ChatInvite.foreground(this,app)
                if (app != lastPackage && app != packageName) reportForeground(app, event.timeStamp)
                lastPackage = app
            }
        }
        lastQuery = now
    }

    private fun reportForeground(foreground: String, time: Long) {
        val remote = Protection.remoteApp(foreground)
        val category = when {
            remote -> "other"
            foreground == "com.google.android.apps.nbu.paisa.user" || foreground.contains("upi", true) || foreground.contains("pay", true) ||
                foreground.contains("bank", true) || foreground.contains("gpay", true) ||
                foreground.contains("phonepe", true) -> "payment"
            foreground.contains("whatsapp", true) || foreground.contains("telegram", true) -> "messaging"
            else -> "other"
        }
        val at = java.time.Instant.ofEpochMilli(time)
        val request = AppRequests.match(foreground,category=="payment",at)
        if (request!=null) {
            SignalDelivery.send(this,"app_foreground","usage_access",category,observedAt=at,
                detail="opened:"+request.label,requested=request)
            return
        }
        if (remote && CloudReview.related(at,"access") == null) return
        if (category == "payment") SignalDelivery.paymentOpened(this,at)
        SignalDelivery.send(this, "app_foreground", "usage_access", category, observedAt = java.time.Instant.ofEpochMilli(time),
            detail = if (remote) "remote" else if (foreground == "com.phonepe.app") "phonepe" else null)
    }

    override fun onDestroy() {
        running = false
        handler.removeCallbacks(poll)
        ChatInvite.clear()
        PostCallShield.clear()
        PaymentBanner.clear()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    companion object {
        var running = false
            private set
        const val ACTION_START = "org.satark.mobile.START_MONITORING"
        const val ACTION_STOP = "org.satark.mobile.STOP_MONITORING"
    }
}
