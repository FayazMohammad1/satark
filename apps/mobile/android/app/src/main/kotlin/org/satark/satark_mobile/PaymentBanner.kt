package org.satark.satark_mobile

import android.app.KeyguardManager
import android.content.Context
import android.graphics.Color
import android.graphics.PixelFormat
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.view.Gravity
import android.view.WindowManager
import android.widget.TextView

/** Short, dismissible advice. Never reads or controls another app's UI. */
internal object PaymentBanner {
    private val handler = Handler(Looper.getMainLooper())
    private var remove: Runnable? = null

    fun clear() { remove?.run() }

    fun show(app: Context, copy: Advice, action: android.app.PendingIntent) {
        if (!app.getSharedPreferences("signal_debug",0).getBoolean("paymentBanner",false) ||
            !Settings.canDrawOverlays(app) || app.getSystemService(KeyguardManager::class.java).isKeyguardLocked) return
        clear()
        val wm = app.getSystemService(WindowManager::class.java)
        val pad = (16*app.resources.displayMetrics.density).toInt()
        val banner = android.widget.LinearLayout(app).apply {
            orientation = android.widget.LinearLayout.VERTICAL
            elevation=pad*.5f
            background=android.graphics.drawable.GradientDrawable().apply {
                cornerRadius=pad*1.4f
                setColor(if (app.nightMode()) 0xff4f2922.toInt() else 0xff8b3825.toInt())
            }
            setPadding(pad/2,0,pad/2,pad/2)
        }
        banner.addView(TextView(app).apply {
            setText("Satark     ×\n${copy.payment}")
            setCompoundDrawablesRelativeWithIntrinsicBounds(R.drawable.ic_satark,0,0,0)
            compoundDrawablePadding=pad/2
            setTextColor(Color.WHITE)

            textSize = 17f
            setPadding(pad,pad,pad,pad)
            setOnClickListener { clear() }
        })
        banner.addView(android.widget.Button(app).apply {
            text = copy.respond
            isAllCaps=false
            background=android.graphics.drawable.GradientDrawable().apply {
                cornerRadius=pad.toFloat()
                setColor(0xffffeddb.toInt())
            }
            setTextColor(0xff622519.toInt())
            setOnClickListener {
                runCatching { action.send() }
                clear()
            }
        })
        val params = WindowManager.LayoutParams(app.resources.displayMetrics.widthPixels-2*pad,-2,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL,PixelFormat.TRANSLUCENT).apply {
            gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL
            y = pad
        }
        runCatching { wm.addView(banner,params) }.getOrElse { return }
        remove = Runnable {
            remove?.let { handler.removeCallbacks(it) }
            remove = null
            runCatching { wm.removeViewImmediate(banner) }
        }.also { handler.postDelayed(it,10000) }
    }
}
