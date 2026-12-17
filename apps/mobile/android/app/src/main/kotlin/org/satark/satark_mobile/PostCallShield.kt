package org.satark.satark_mobile

import android.app.KeyguardManager
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.provider.Settings
import android.view.*
import android.widget.*
import java.util.UUID
import kotlin.math.abs

internal data class ShieldOffer(val call: UUID, val run: String, val start: Long) {
    fun valid(now: Long, current: String?) = current == run && now - start in 0L until 120000L
}

internal fun overDismissTarget(x: Float, y: Float, left: Int, top: Int, size: Int): Boolean {
    val radius = size / 2f
    val dx = x - left - radius
    val dy = y - top - radius
    return radius > 0 && dx*dx + dy*dy <= radius*radius
}

/** Only an actual tap queues a picker. Exported activity intents never supply the call ID. */
internal object PostCallShield {
    private val main = Handler(Looper.getMainLooper())
    private var remove: (() -> Unit)? = null
    private var tapped: ShieldOffer? = null

    fun clear() {
        remove?.invoke()
        tapped = null
    }

    fun enabled(app: Context, run: String): Boolean {
        val prefs = app.getSharedPreferences("signal_debug", Context.MODE_PRIVATE)
        return prefs.getBoolean("monitoring",false) && prefs.getBoolean("shield",false) &&
            prefs.getString("runId",null) == run && Settings.canDrawOverlays(app)
    }

    fun take(app: Context): ShieldOffer? {
        val offer = tapped ?: return null
        tapped = null
        return offer.takeIf { enabled(app,it.run) && it.valid(SystemClock.elapsedRealtime(),it.run) }
    }

    fun show(app: Context, call: UUID, run: String) {
        clear()
        if (!enabled(app,run) || app.getSystemService(KeyguardManager::class.java).isKeyguardLocked) return
        val offer = ShieldOffer(call,run,SystemClock.elapsedRealtime())
        val wm = app.getSystemService(WindowManager::class.java)
        val metrics = app.resources.displayMetrics
        fun dp(n: Int) = (n*metrics.density).toInt()
        val layout = LinearLayout(app).apply { gravity = Gravity.CENTER_VERTICAL }
        val hint = TextView(app).apply {
            text = "Was that call a scam?\nTap to check a recording"
            setTextColor(Color.WHITE)
            textSize = 14f
            setPadding(dp(12),dp(8),dp(12),dp(8))
            background = GradientDrawable().apply { setColor(if (app.nightMode()) 0xff254650.toInt() else 0xff133840.toInt()); cornerRadius = dp(16).toFloat() }
        }
        val button = ImageButton(app).apply {
            contentDescription = "Check a recording of the last call"
            elevation=dp(5).toFloat()
            setImageResource(R.drawable.post_call_shield)
            background = GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(if (app.nightMode()) 0xff205952.toInt() else 0xff00665b.toInt()) }
        }
        layout.addView(hint)
        layout.addView(button,dp(54),dp(54))
        val params = WindowManager.LayoutParams(-2,-2,WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL,
            PixelFormat.TRANSLUCENT).apply {
            gravity = Gravity.RIGHT or Gravity.TOP
            x = dp(12)
            y = metrics.heightPixels / 3
        }
        val target = TextView(app).apply {
            text = "×"
            gravity = Gravity.CENTER
            textSize = 36f
            setTextColor(Color.WHITE)
            contentDescription = "Drop to dismiss"
            background = GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(0xff462c30.toInt()) }
        }
        val targetParams = WindowManager.LayoutParams(dp(76),dp(76),params.type,
            params.flags or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE,PixelFormat.TRANSLUCENT).apply {
            gravity = Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL
            y = dp(36)
        }
        fun hideTarget() {
            if (target.parent != null) runCatching { wm.removeViewImmediate(target) }
        }
        val position = IntArray(2)
        fun hit(event: MotionEvent): Boolean {
            if (!target.isAttachedToWindow) return false
            target.getLocationOnScreen(position)
            return overDismissTarget(event.rawX,event.rawY,position[0],position[1],target.width)
        }
        val hide = Runnable { hint.visibility = View.GONE }
        val expire = Runnable { clear() }
        fun open() {
            if (!enabled(app,run) || !offer.valid(SystemClock.elapsedRealtime(),run) ||
                app.getSystemService(KeyguardManager::class.java).isKeyguardLocked) { clear(); return }
            tapped = offer
            runCatching {
                app.startActivity(Intent(app,MainActivity::class.java).setAction("org.satark.OPEN_SHIELD").addFlags(
                    Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP))
            }.onFailure { tapped = null }
            remove?.invoke()
        }
        button.setOnClickListener { open() }
        hint.setOnClickListener { open() }
        var x = 0f
        var y = 0f
        var dragging = false
        val slop = ViewConfiguration.get(app).scaledTouchSlop
        button.setOnTouchListener { view, event ->
            when(event.actionMasked) {
                MotionEvent.ACTION_DOWN -> { x = event.rawX; y = event.rawY; dragging = false }
                MotionEvent.ACTION_MOVE -> {
                    val dx = event.rawX-x
                    val dy = event.rawY-y
                    if (dragging || abs(dx)>slop || abs(dy)>slop) {
                        if (!dragging) runCatching { wm.addView(target,targetParams) }
                        dragging = true
                        (target.background as GradientDrawable).setColor(
                            if (hit(event)) 0xffcd302f.toInt() else 0xff462c30.toInt())
                        hint.visibility = View.GONE
                        params.x = (params.x-dx).toInt().coerceIn(0,(metrics.widthPixels-view.width).coerceAtLeast(0))
                        params.y = (params.y+dy).toInt().coerceIn(0,(metrics.heightPixels-view.height).coerceAtLeast(0))
                        x = event.rawX
                        y = event.rawY
                        runCatching { wm.updateViewLayout(layout,params) }.onFailure { clear() }
                    }
                }
                MotionEvent.ACTION_UP -> {
                    if (!dragging) view.performClick()
                    else if (hit(event)) clear()
                    else hideTarget()
                }
                MotionEvent.ACTION_CANCEL -> hideTarget()
            }
            true
        }
        runCatching { wm.addView(layout,params) }.getOrElse { return }
        remove = {
            remove = null
            hideTarget()
            main.removeCallbacks(hide)
            main.removeCallbacks(expire)
            runCatching { wm.removeViewImmediate(layout) }
        }
        main.postDelayed(hide,3000)
        main.postDelayed(expire,120000)
    }
}
