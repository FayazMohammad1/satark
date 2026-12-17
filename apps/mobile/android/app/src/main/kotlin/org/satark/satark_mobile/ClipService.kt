package org.satark.satark_mobile

import android.app.*
import android.content.Intent
import android.os.*

class ClipService : Service() {
    companion object { internal val recorder = ReviewRecorder() }
    private val timer = Handler(Looper.getMainLooper())
    private val stop = Runnable { endClip() }

    override fun onBind(intent: Intent?) = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == "stop") {
            endClip()
            return START_NOT_STICKY
        }
        val action = PendingIntent.getService(this, 0, Intent(this, ClipService::class.java).setAction("stop"),
            PendingIntent.FLAG_IMMUTABLE)
        val notification = if (Build.VERSION.SDK_INT >= 26) {
            getSystemService(NotificationManager::class.java).createNotificationChannel(
                NotificationChannel("review-mic","Microphone recording",NotificationManager.IMPORTANCE_DEFAULT))
            Notification.Builder(this,"review-mic")
        } else {
            @Suppress("DEPRECATION")
            Notification.Builder(this)
        }
        startForeground(3142,notification.setSmallIcon(android.R.drawable.ic_btn_speak_now)
            .setContentTitle("Satark is recording the microphone")
            .setContentText("Return to Satark to review the clip.")
            .setOngoing(true).addAction(Notification.Action.Builder(null,"Stop recording",action).build()).build())
        timer.postDelayed(stop,150000)
        return START_NOT_STICKY
    }

    private fun endClip() {
        recorder.finish()
        ReviewShortcut.stopClip?.invoke()
        stopSelf()
    }

    override fun onDestroy() {
        timer.removeCallbacks(stop)
        recorder.finish()
        super.onDestroy()
    }
}
