package org.satark.satark_mobile

import android.app.KeyguardManager
import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.view.Gravity
import android.view.WindowManager
import android.widget.TextView
import java.util.UUID

internal fun Context.nightMode() = resources.configuration.uiMode and
    android.content.res.Configuration.UI_MODE_NIGHT_MASK == android.content.res.Configuration.UI_MODE_NIGHT_YES

/** The shortcut opens the consent page only. It cannot start screen sharing. */
internal object ChatInvite {
    data class Match(val app:String,val sender:UUID,val run:String,val time:Long)
    private var latest:Match? = null
    private var shown:Match? = null
    private var remove:Runnable? = null
    private val main=Handler(Looper.getMainLooper())
    var capturing=false

    fun current(context:Context):Match? {
        val prefs=context.getSharedPreferences("signal_debug",0)
        return latest?.takeIf { System.currentTimeMillis()-it.time in 0..300000L &&
            prefs.getBoolean("monitoring",false) && prefs.getBoolean("cloudReview",false) &&
            prefs.getString("runId",null)==it.run }
    }

    fun received(context:Context,app:String,sender:UUID,time:Long) {
        if (Build.VERSION.SDK_INT<34 || context.applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE==0) return
        val run=context.getSharedPreferences("signal_debug",0).getString("runId",null) ?: return
        if (time>(latest?.time ?: 0L)) latest=Match(app,sender,run,time)
    }

    fun dismiss() { remove?.run() }
    fun clear() { dismiss(); latest=null; shown=null }

    fun foreground(context:Context,app:String) {
        dismiss()
        val match=current(context) ?: return
        if (capturing || match.app!=app || match==shown || System.currentTimeMillis()-match.time>120000L ||
            !context.getSharedPreferences("signal_debug",0).getBoolean("chatShortcut",false) ||
            !Settings.canDrawOverlays(context) || context.getSystemService(KeyguardManager::class.java).isKeyguardLocked) return
        val wm=context.getSystemService(WindowManager::class.java)
        val pad=(14*context.resources.displayMetrics.density).toInt()
        val label=TextView(context).apply {
            text="Check chat"
            setTypeface(null,android.graphics.Typeface.BOLD)
            elevation=pad*.45f
            minHeight=(48*resources.displayMetrics.density).toInt()
            textSize=15f
            setTextColor(Color.WHITE)
            setCompoundDrawablesWithIntrinsicBounds(R.drawable.post_call_shield,0,0,0)
            compoundDrawablePadding=pad/2
            setPadding(pad,pad/2,pad,pad/2)
            background=GradientDrawable().apply { setColor(if (context.nightMode()) 0xff205952.toInt() else 0xff005f56.toInt()); cornerRadius=pad*2f }
            setOnLongClickListener { dismiss(); true }
            setOnClickListener {
                runCatching {
                    context.startActivity(Intent().setClassName(context,context.packageName+".ChatProbeActivity")
                        .putExtra("shortcut",true).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                }
                dismiss()
            }
        }
        val params=WindowManager.LayoutParams(-2,-2,WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL,
            PixelFormat.TRANSLUCENT).apply { gravity=Gravity.TOP or Gravity.END; x=pad; y=pad*7 }
        runCatching { wm.addView(label,params) }.getOrElse { return }
        shown=match
        remove=Runnable {
            remove?.let { main.removeCallbacks(it) }
            remove=null
            runCatching { wm.removeViewImmediate(label) }
        }.also { main.postDelayed(it,30000) }
    }
}
