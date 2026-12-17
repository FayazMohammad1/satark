package org.satark.satark_mobile

import android.app.*
import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
import android.content.*
import android.content.pm.ServiceInfo
import android.graphics.PixelFormat
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.media.ImageReader
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionManager
import android.os.*
import android.view.WindowManager

@android.annotation.TargetApi(34)
class ChatProbeService : Service() {
    companion object {
        internal val probe = ChatProbe()
        const val STOP = "org.satark.STOP_CHAT_TEST"
        private const val CHANNEL = "satark-chat-test"
        private const val ID = 3170

        fun showResult(context:Context, result:String) {
            val open=PendingIntent.getActivity(context,1,Intent(context,ChatProbeActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP),PendingIntent.FLAG_IMMUTABLE)
            context.getSystemService(NotificationManager::class.java).notify(ID+1,Notification.Builder(context,CHANNEL)
                .setSmallIcon(R.drawable.ic_satark).setContentTitle("Satark · WhatsApp check")
                .setContentText(result).setVisibility(Notification.VISIBILITY_PRIVATE)
                .setContentIntent(open).setAutoCancel(true).setTimeoutAfter(ChatProbe.RETAIN).build())
        }

        fun allowed(context: Context): Boolean {
            val ops = context.getSystemService(AppOpsManager::class.java)
            return ops.unsafeCheckOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS,
                android.os.Process.myUid(),context.packageName)==AppOpsManager.MODE_ALLOWED
        }
    }

    private val main = Handler(Looper.getMainLooper())
    private var projection: MediaProjection? = null
    private var reader: ImageReader? = null
    private var display: VirtualDisplay? = null
    private var engine: ChatOcr? = null
    private var session: ChatSession? = null
    private val flush = object: Runnable {
        override fun run() {
            val review=session ?: return
            val now=SystemClock.elapsedRealtime()
            if (closed || !probe.active || !review.waiting || now-probe.started>=ChatProbe.LIMIT) return
            if (visible && !processing && allowed(this@ChatProbeService) &&
                !getSystemService(KeyguardManager::class.java).isKeyguardLocked) {
                val pkg=foregroundApp()
                if (ChatProbe.eligible(pkg)) review.pendingFrame?.let { review.accept(it,pkg,now,probe) }
            }
            if (review.waiting) main.postDelayed(this,1500)
        }
    }
    private var processing = false
    private var visible = true
    private var closed = false
    private var since = 0L
    private var foreground: String? = null
    private val latest=LatestFrame<android.media.Image>()
    private var scheduled=false
    private val scan=Runnable {
        scheduled=false
        if (!closed && !processing) {
            val now=SystemClock.elapsedRealtime()
            runCatching { latest.take(now)?.use { readFrame(it,now) } }.onFailure {
                processing=false
                probe.failed()
            }
            scheduleScan()
        }
    }

    private fun scheduleScan() {
        if (closed || processing || scheduled) return
        val delay=latest.delay(SystemClock.elapsedRealtime()) ?: return
        scheduled=true
        main.postDelayed(scan,delay)
    }

    private fun dropFrames() {
        main.removeCallbacks(scan)
        scheduled=false
        latest.clear()
    }
    private val callback = object : MediaProjection.Callback() {
        override fun onStop() = finishTest("Android stopped sharing")
        override fun onCapturedContentVisibilityChanged(isVisible: Boolean) {
            visible = isVisible
            if (!visible) dropFrames()
        }
        override fun onCapturedContentResize(width: Int,height: Int) {
            if (!closed && display!=null && width>0 && height>0) {
                runCatching { resize(width,height) }.onFailure { finishTest("Could not resize the shared window") }
            }
        }
    }
    private val locked = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            finishTest("Screen locked")
            probe.clear()
        }
    }

    override fun onBind(intent: Intent?) = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action==STOP) {
            finishTest("Stopped")
            return START_NOT_STICKY
        }
        if (projection!=null || closed) return START_NOT_STICKY
        try {
            val data = requireNotNull(intent?.getParcelableExtra("grant",Intent::class.java))
            val review=intent.getBooleanExtra("review",false)
            if (review) {
                val target=requireNotNull(ChatInvite.current(this))
                check(target.sender.toString()==intent.getStringExtra("peer") && target.run==intent.getStringExtra("run"))
                session=ChatSession(applicationContext,target)
            }
            val nm = getSystemService(NotificationManager::class.java)
            nm.createNotificationChannel(NotificationChannel(CHANNEL,"Live Chat Shield",NotificationManager.IMPORTANCE_LOW))
            check(nm.areNotificationsEnabled() && nm.getNotificationChannel(CHANNEL).importance!=NotificationManager.IMPORTANCE_NONE)
            nm.cancel(ID+1)
            val stop = PendingIntent.getService(this,0,Intent(this,javaClass).setAction(STOP),PendingIntent.FLAG_IMMUTABLE)
            val open = PendingIntent.getActivity(this,0,Intent(this,ChatProbeActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP),PendingIntent.FLAG_IMMUTABLE)
            val notification = Notification.Builder(this,CHANNEL).setSmallIcon(R.drawable.ic_satark)
                .setContentTitle("Satark · Live Chat Shield")
                .setContentText(if (review) "WhatsApp · Automatic scoring when sharing ends" else "Local only · 60 seconds")
                .setOngoing(true).setContentIntent(open)
                .addAction(Notification.Action.Builder(null as android.graphics.drawable.Icon?,"Stop",stop).build()).build()
            startForeground(ID,notification,ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION)
            registerReceiver(locked,IntentFilter(Intent.ACTION_SCREEN_OFF),RECEIVER_NOT_EXPORTED)
            check(allowed(this))
            since = intent.getLongExtra("since",System.currentTimeMillis())
            val capture = requireNotNull(getSystemService(MediaProjectionManager::class.java)
                .getMediaProjection(Activity.RESULT_OK,data))
            projection = capture
            capture.registerCallback(callback,main)
            ChatInvite.capturing=true
            ChatInvite.dismiss()
            engine = ChatOcr(intent.getBooleanExtra("hindi",false))
            probe.start(SystemClock.elapsedRealtime())
            probe.assessment=if (review) "Waiting for the matching WhatsApp number" else "Local only"
            val bounds = getSystemService(WindowManager::class.java).maximumWindowMetrics.bounds
            resize(bounds.width(),bounds.height())
            main.postDelayed({ finishTest("One-minute check complete") },ChatProbe.LIMIT)
        } catch (_: Exception) {
            finishTest("Screen sharing unavailable. Check usage access, notifications and Android sharing settings.")
        }
        return START_NOT_STICKY
    }

    private fun resize(width: Int, height: Int) {
        val scale = minOf(1.0,2160.0/maxOf(width,height))
        val w = (width*scale).toInt().coerceAtLeast(16)
        val h = (height*scale).toInt().coerceAtLeast(16)
        if (reader?.width==w && reader?.height==h) return
        dropFrames()
        val previous = reader
        val output = ImageReader.newInstance(w,h,PixelFormat.RGBA_8888,3)
        reader = output
        try {
            val dpi = resources.displayMetrics.densityDpi
            val existing = display
            if (existing==null) {
                display = requireNotNull(projection!!.createVirtualDisplay("SatarkLocalTest",w,h,dpi,
                    DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR,output.surface,null,main))
            } else {
                existing.resize(w,h,dpi)
                existing.surface = output.surface
            }
            output.setOnImageAvailableListener({ source ->
                if (!closed && source===reader) {
                    runCatching { source.acquireLatestImage() }.getOrNull()?.let { image ->
                        if (!visible) image.close()
                        else {
                            latest.replace(image)
                            scheduleScan()
                        }
                    }
                }
            },main)
        } finally { previous?.close() }
    }

    private fun readFrame(image:android.media.Image,now:Long) {
        if (!allowed(this) || getSystemService(KeyguardManager::class.java).isKeyguardLocked) {
            finishTest("Access ended")
            return
        }
        if (!probe.sampling(now,foregroundApp(),visible)) return
        val pkg=foreground
        val bitmap=ChatOcr.frame(image)
        if (!ChatOcr.maskComposer(bitmap)) {
            bitmap.recycle()
            probe.lastGate="Chat input bar not detected · close the keyboard and use the default WhatsApp theme."
            return
        }
        if (probe.lastGate.startsWith("Chat input")) probe.lastGate=""
        if (!probe.changed(ChatOcr.fingerprint(bitmap))) {
            bitmap.recycle()
            return
        }
        processing=true
        engine!!.read(bitmap) { frame ->
            processing=false
            if (!closed) {
                val at=SystemClock.elapsedRealtime()
                if (frame==null || !visible || foregroundApp()!=pkg || !allowed(this) ||
                    getSystemService(KeyguardManager::class.java).isKeyguardLocked) {
                    probe.failed()
                } else {
                    probe.received(frame,at) {
                        main.removeCallbacks(flush)
                        session?.accept(frame,pkg,at,probe)
                        if (session?.waiting==true) main.postDelayed(flush,1500)
                    }
                }
                scheduleScan()
            }
        }
    }

    private fun foregroundApp(): String? {
        val end = System.currentTimeMillis()
        val events = getSystemService(UsageStatsManager::class.java).queryEvents(maxOf(since,end-120000),end) ?: return null
        val event = UsageEvents.Event()
        while (events.hasNextEvent()) {
            events.getNextEvent(event)
            when (event.eventType) {
                UsageEvents.Event.ACTIVITY_RESUMED -> foreground = event.packageName
                UsageEvents.Event.ACTIVITY_PAUSED -> if (foreground==event.packageName) foreground = null
            }
        }
        return foreground
    }

    private fun finishTest(reason: String) {
        if (closed) return
        closed = true
        ChatInvite.capturing=false
        val review=session
        session=null
        val eligible=review?.takeIf { it.ready() && allowed(this) &&
            !getSystemService(KeyguardManager::class.java).isKeyguardLocked }
        probe.finishCapture(reason,eligible?.order.orEmpty()) {
            eligible?.send(probe)
        }
        getSharedPreferences("signal_debug",0).edit().putString("chatDiagnostics",probe.diagnostics()+" end="+reason).apply()
        dropFrames()
        main.removeCallbacksAndMessages(null)
        runCatching { unregisterReceiver(locked) }
        runCatching { projection?.unregisterCallback(callback) }
        runCatching { display?.release() }
        runCatching { reader?.close() }
        runCatching { projection?.stop() }
        runCatching { engine?.close() }
        val finishedAt = probe.lastResult
        Handler(Looper.getMainLooper()).postDelayed({
            if (!probe.active && probe.lastResult==finishedAt) probe.expire(SystemClock.elapsedRealtime())
        },ChatProbe.RETAIN)
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    override fun onDestroy() {
        finishTest("Service ended")
        super.onDestroy()
    }
}
