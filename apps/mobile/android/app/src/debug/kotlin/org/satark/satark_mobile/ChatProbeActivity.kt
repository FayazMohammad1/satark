package org.satark.satark_mobile

import android.app.Activity
import android.app.NotificationManager
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.Typeface
import android.media.projection.MediaProjectionManager
import android.os.*
import android.provider.Settings
import android.view.WindowManager
import android.widget.*

@android.annotation.TargetApi(34)
class ChatProbeActivity : Activity() {
    private val probe get() = ChatProbeService.probe
    private val main = Handler(Looper.getMainLooper())
    private lateinit var status: TextView
    private lateinit var preview: TextView
    private lateinit var conversation: LinearLayout
    private lateinit var consent: CheckBox
    private lateinit var hindi: CheckBox
    private val candidate by lazy { ChatInvite.current(this) }
    private var rendered:List<Bubble> = emptyList()
    private lateinit var start: Button
    private lateinit var sample: Button
    private lateinit var clear: Button
    private var waiting = false
    private var testing = false
    private var since = 0L
    private val tick = object : Runnable {
        override fun run() { render(); main.postDelayed(this,500) }
    }

    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        val body = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            val d = (20*resources.displayMetrics.density).toInt()
            setPadding(d,d*2,d,d)
            setBackgroundColor(Color.WHITE)
        }
        setContentView(ScrollView(this).apply { addView(body) })
        fun line(value: String, size: Float = 16f, bold: Boolean = false) = TextView(this).apply {
            text = value
            textSize = size
            setTextColor(if (bold) 0xff075d50.toInt() else 0xff243e3a.toInt())
            if (bold) setTypeface(null,Typeface.BOLD)
            setPadding(0,14,0,14)
            isSaveEnabled = false
            body.addView(this)
        }
        fun button(label: String, action: () -> Unit) = Button(this).apply {
            text = label
            isAllCaps = false
            setOnClickListener { action() }
            body.addView(this)
        }
        line("Live Chat Shield",25f,true)
        line("WhatsApp  ·  60 seconds",17f,true)
        line("Use a consenting one-to-one chat. Choose One app → WhatsApp. Cancel if Android offers only the entire screen. Keep the number visible. Close the keyboard to show more messages.")
        line("Text stays local by default. Names and private details can remain. No screenshots are saved. Preview clears on exit or after two minutes. Notification monitoring continues separately.",14f)
        hindi=CheckBox(this).apply {
            text="Hindi (Devanagari) and English"
            isSaveEnabled=false
            body.addView(this)
        }
        consent=CheckBox(this).apply {
            text="For this session, send filtered messages visible at the start (including earlier messages) and new turns to Gemini via Satark. Keep it in the 30-minute risk context. At high risk, share the summary and activity with linked family."
            isSaveEnabled=false
            isEnabled=candidate!=null
            body.addView(this)
        }
        if (candidate==null) line("AI review needs monitoring, notification AI and a recent unsaved WhatsApp message. Reopen this page after receiving one.",14f)
        else line("For AI review, show the same unsaved number and its latest notification message in the chat. Uncertain speakers are skipped.",14f)
        start = button("Start WhatsApp session") {
            if (probe.active) stopCapture() else begin()
        }
        sample = button("Try a built-in English sample") {
            testing = true
            probe.start(SystemClock.elapsedRealtime())
            render()
            val engine = ChatOcr()
            engine.read(ChatOcr.sample()) { lines ->
                engine.close()
                if (!isDestroyed && !isFinishing) {
                    if (lines!=null) probe.frame(lines,SystemClock.elapsedRealtime())
                    probe.stop(if (probe.latest.isBlank()) "Sample failed" else "Built-in sample · no screen shared")
                    testing = false
                    render()
                    main.postDelayed({ probe.expire(SystemClock.elapsedRealtime()) },ChatProbe.RETAIN)
                }
            }
        }
        status = line("",17f,true)
        preview = line("",17f)
        conversation=LinearLayout(this).apply { orientation=LinearLayout.VERTICAL; body.addView(this) }
        clear = button("Clear chat preview") { probe.clear(); render() }
        button("Done") { finish() }
    }

    private fun render() {
        val now = SystemClock.elapsedRealtime()
        probe.expire(now)
        start.isEnabled = !waiting && !testing
        start.text = if (probe.active) "Stop sharing" else "Start WhatsApp session"
        sample.isEnabled = !waiting && !testing && !probe.active
        consent.isEnabled=sample.isEnabled && candidate!=null
        hindi.isEnabled=sample.isEnabled
        clear.isEnabled = sample.isEnabled && probe.latest.isNotEmpty()
        val remaining = ((ChatProbe.LIMIT-now+probe.started)/1000).coerceAtLeast(0)
        status.text = when {
            testing -> "Reading the sample…"
            waiting -> "Waiting for Android…"
            probe.active -> "${probe.status} · ${remaining}s left"
            else -> probe.status
        }
        val cloudStatus=if (probe.lastGate.isNotEmpty() && probe.submitted==0) "" else probe.assessment
        preview.text=listOf(cloudStatus,probe.lastGate,probe.summary,if (probe.bubbles.isEmpty()) "No readable messages yet." else
            "${probe.bubbles.size} messages · estimated speakers")
            .filter { it.isNotBlank() }.joinToString("\n")
        if (rendered!=probe.bubbles) {
            rendered=probe.bubbles
            conversation.removeAllViews()
            val pad=(12*resources.displayMetrics.density).toInt()
            for (bubble in rendered) {
                val mine=bubble.side==Side.ME
                val shade=when (bubble.side) {
                    Side.ME -> 0xffd5f5df.toInt()
                    Side.THEM -> 0xffe5effe.toInt()
                    Side.UNKNOWN -> 0xffeeeeee.toInt()
                }
                val view=TextView(this).apply {
                    text=android.text.SpannableString(bubble.side.label+"\n"+bubble.text).apply {
                        setSpan(android.text.style.StyleSpan(Typeface.BOLD),0,bubble.side.label.length,0)
                    }
                    setTextColor(0xff163d34.toInt())
                    textSize=17f
                    setPadding(pad,pad,pad,pad)
                    maxWidth=(resources.displayMetrics.widthPixels*.78).toInt()
                    background=android.graphics.drawable.GradientDrawable().apply {
                        cornerRadius=pad.toFloat()
                        setColor(shade)
                    }
                }
                conversation.addView(view,LinearLayout.LayoutParams(-2,-2).apply {
                    gravity=if (mine) android.view.Gravity.END else android.view.Gravity.START
                    bottomMargin=pad
                })
            }
        }
    }

    @Suppress("DEPRECATION")
    private fun begin() {
        probe.clear()
        if (checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS)!=PackageManager.PERMISSION_GRANTED) {
            requestPermissions(arrayOf(android.Manifest.permission.POST_NOTIFICATIONS),81)
            probe.stop("Allow notifications for the Stop button, then start again.")
        } else if (!getSystemService(NotificationManager::class.java).areNotificationsEnabled()) {
            probe.stop("Enable Satark notifications first.")
        } else if (!ChatProbeService.allowed(this)) {
            probe.stop("Allow Satark usage access to check when WhatsApp is visible, then start again.")
            startActivity(Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS))
        } else {
            since = System.currentTimeMillis()
            waiting = true
            runCatching {
                startActivityForResult(getSystemService(MediaProjectionManager::class.java).createScreenCaptureIntent(),82)
            }.onFailure { waiting = false; probe.stop("Android screen sharing unavailable") }
        }
        render()
    }

    @Deprecated("Android activity result")
    override fun onActivityResult(code: Int, result: Int, data: Intent?) {
        super.onActivityResult(code,result,data)
        if (code!=82 || !waiting) return
        waiting = false
        if (result!=RESULT_OK || data==null) {
            probe.stop("Sharing cancelled")
            return
        }
        val review=consent.isChecked
        consent.isChecked=false
        runCatching {
            startForegroundService(Intent(this,ChatProbeService::class.java).putExtra("grant",data).putExtra("since",since)
                .putExtra("hindi",hindi.isChecked).putExtra("review",review)
                .putExtra("peer",candidate?.sender?.toString()).putExtra("run",candidate?.run))
        }.onFailure { probe.stop("Could not start screen test. Try again with Satark visible.") }
    }

    private fun stopCapture() {
        stopService(Intent(this,ChatProbeService::class.java))
    }

    override fun onResume() { super.onResume(); tick.run() }
    override fun onPause() { main.removeCallbacks(tick); super.onPause() }
    override fun onDestroy() {
        main.removeCallbacksAndMessages(null)
        if (isFinishing) {
            if (probe.active && !testing) stopCapture()
            probe.clear()
        }
        super.onDestroy()
    }
}
