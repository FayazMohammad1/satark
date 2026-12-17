package org.satark.satark_mobile

import android.app.Activity
import android.app.NotificationManager
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.content.res.Configuration
import android.view.View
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
    private var candidate: ChatInvite.Match? = null
    private var reviewRequested=false
    private var useHindi=false
    private var requestingNotifications=false
    private var requestingUsage=false
    private lateinit var done:Button
    private lateinit var info:TextView
    private val night get() = resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK == Configuration.UI_MODE_NIGHT_YES
    private val ink get() = if (night) 0xffe6f3f3.toInt() else 0xff132d39.toInt()
    private val accent get() = if (night) 0xff84e6d0.toInt() else 0xff006558.toInt()
    private val surface get() = if (night) 0xff14272f.toInt() else 0xfff4f9f8.toInt()
    private fun dp(n:Int)=(n*resources.displayMetrics.density).toInt()
    private fun rounded(color:Int,radius:Int)=GradientDrawable().apply {
        setColor(color)
        cornerRadius=dp(radius).toFloat()
    }
    private var rendered:List<Bubble> = emptyList()
    private lateinit var start: Button
    private lateinit var sample: Button
    private lateinit var clear: Button
    private var waiting = false
    private var testing = false
    private var launching=false
    private var since = 0L
    private val tick = object : Runnable {
        override fun run() { render(); main.postDelayed(this,500) }
    }

    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        candidate=ChatInvite.current(this)
        if (state!=null) {
            waiting=state.getBoolean("waiting")
            since=state.getLong("since")
            requestingNotifications=state.getBoolean("notifications")
            requestingUsage=state.getBoolean("usage")
            useHindi=state.getBoolean("hindi")
            reviewRequested=state.getBoolean("review")
            if (reviewRequested && (candidate?.sender?.toString()!=state.getString("peer") ||
                    candidate?.run!=state.getString("run") || candidate?.app!=state.getString("app"))) {
                waiting=false
                requestingNotifications=false
                requestingUsage=false
                reviewRequested=false
                if (!probe.active) probe.stop("The chat changed. Please review consent again.")
            }
        }
        val body=LinearLayout(this).apply {
            orientation=LinearLayout.VERTICAL
            setPadding(dp(22),dp(20),dp(22),dp(14))
        }
        setContentView(ScrollView(this).apply {
            background=rounded(surface,26)
            clipToOutline=true
            addView(body)
        })
        fun line(value:String,size:Float=15f,bold:Boolean=false)=TextView(this).apply {
            text=value
            textSize=size
            setTextColor(if (bold) accent else ink)
            if (bold) setTypeface(null,Typeface.BOLD)
            setLineSpacing(dp(2).toFloat(),1f)
            setPadding(0,dp(4),0,dp(4))
            isSaveEnabled=false
            body.addView(this)
        }
        fun button(label:String,primary:Boolean=false,action:()->Unit)=Button(this).apply {
            text=label
            isAllCaps=false
            textSize=15f
            setTextColor(if (primary) surface else accent)
            setTypeface(null,Typeface.BOLD)
            background=rounded(if (primary) accent else Color.TRANSPARENT,20)
            minHeight=dp(48)
            setOnClickListener { action() }
            body.addView(this,LinearLayout.LayoutParams(-1,-2).apply { topMargin=dp(4) })
        }
        line("SATARK    /    WHATSAPP",12f,true).apply {
            letterSpacing=.1f
            val logo=getDrawable(R.drawable.ic_satark)?.mutate()
            logo?.setTint(accent)
            setCompoundDrawablesRelativeWithIntrinsicBounds(logo,null,null,null)
            compoundDrawablePadding=dp(8)
        }
        line("Live Chat Shield",23f,true)
        line("Choose One app → WhatsApp. Keep the number and latest message visible. Share only with everyone’s consent.",15f)
        info=line("For 60 seconds, Satark checks the visible chat every 5 seconds. Images stay on this phone. Stop from the notification.",14f)
        consent=CheckBox(this).apply {
            text="Use Gemini for this session"
            setTextColor(ink)
            setTypeface(null,Typeface.BOLD)
            isSaveEnabled=false
            minHeight=dp(48)
            body.addView(this)
        }
        if (candidate==null) line("AI needs a recent unsaved WhatsApp notification, monitoring and AI scoring. Local review is available.",14f)
        else line("Gemini receives filtered visible messages and new replies. Private details may remain. Satark uses 30 minutes of context and shares a high-risk summary with linked family.",14f)
        hindi=CheckBox(this).apply {
            text="Read Hindi and English"
            setTextColor(ink)
            isSaveEnabled=false
            minHeight=dp(48)
            body.addView(this)
        }
        start=button("Start screen sharing",true) {
            if (probe.active) stopCapture() else {
                reviewRequested=consent.isChecked
                useHindi=hindi.isChecked
                begin()
            }
        }
        status=line("",15f,true)
        preview=line("",14f)
        conversation=LinearLayout(this).apply { orientation=LinearLayout.VERTICAL; body.addView(this) }
        sample=button("Try a sample") {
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
        clear = button("Clear chat preview") { probe.clear(); render() }
        done=button("Cancel") { if (!probe.active && !launching) probe.clear(); finish() }
        if (intent.getBooleanExtra("shortcut",false)) sample.visibility=View.GONE
        render()
    }

    private fun render() {
        if (launching && probe.active) {
            launching=false
            if (intent.getBooleanExtra("shortcut",false)) {
                finish()
                return
            }
        }
        val now = SystemClock.elapsedRealtime()
        probe.expire(now)
        start.isEnabled = !launching && !waiting && !testing && !requestingNotifications && !requestingUsage
        start.text = if (probe.active) "Stop sharing" else "Start screen sharing"
        done.text=if (probe.active && !testing) "Close and keep sharing" else if (probe.latest.isEmpty()) "Cancel" else "Done"
        sample.isEnabled=start.isEnabled && !probe.active
        info.visibility=if (probe.latest.isEmpty()) View.VISIBLE else View.GONE
        clear.visibility=if (probe.latest.isNotEmpty() && !probe.active) View.VISIBLE else View.GONE
        preview.visibility=if (probe.active || probe.scans>0 || probe.lastGate.isNotBlank()) View.VISIBLE else View.GONE
        status.visibility=if (probe.status=="Ready" && !waiting && !launching) View.GONE else View.VISIBLE
        consent.isEnabled=sample.isEnabled && candidate!=null
        hindi.isEnabled=sample.isEnabled
        clear.isEnabled = sample.isEnabled && probe.latest.isNotEmpty()
        val remaining = ((ChatProbe.LIMIT-now+probe.started)/1000).coerceAtLeast(0)
        status.text = when {
            testing -> "Reading the sample…"
            launching -> "Starting your check…"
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
                    Side.ME -> if (night) 0xff16473f.toInt() else 0xffcef2e6.toInt()
                    Side.THEM -> if (night) 0xff233f58.toInt() else 0xffe0ebfb.toInt()
                    Side.UNKNOWN -> if (night) 0xff32434b.toInt() else 0xffe5e9eb.toInt()
                }
                val view=TextView(this).apply {
                    text=android.text.SpannableString(bubble.side.label+"\n"+bubble.text).apply {
                        setSpan(android.text.style.StyleSpan(Typeface.BOLD),0,bubble.side.label.length,0)
                    }
                    setTextColor(ink)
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
        if (probe.active || waiting) return
        probe.clear()
        if (reviewRequested && !matchesCurrent()) {
            consent.isChecked=false
            probe.stop("The chat changed. Reopen the shield for the latest message.")
        } else if (checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS)!=PackageManager.PERMISSION_GRANTED) {
            requestingNotifications=true
            requestPermissions(arrayOf(android.Manifest.permission.POST_NOTIFICATIONS),81)
        } else if (!getSystemService(NotificationManager::class.java).areNotificationsEnabled()) {
            probe.stop("Enable Satark notifications first.")
        } else if (!ChatProbeService.allowed(this)) {
            probe.stop("Allow Satark usage access to check when WhatsApp is visible, then start again.")
            requestingUsage=true
            runCatching { startActivity(Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS)) }
                .onFailure { requestingUsage=false }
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
        val review=reviewRequested
        if (review && !matchesCurrent()) {
            probe.stop("Chat changed. Reopen the shield to check the new chat.")
            consent.isChecked=false
            return
        }
        consent.isChecked=false
        runCatching {
            startForegroundService(Intent(this,ChatProbeService::class.java).putExtra("grant",data).putExtra("since",since)
                .putExtra("hindi",useHindi).putExtra("review",review)
                .putExtra("peer",candidate?.sender?.toString()).putExtra("run",candidate?.run))
            launching=true
            // Wait until the foreground service owns the grant before closing the
            // shortcut window. The picker may have put WhatsApp on top already.
            main.post(object:Runnable {
                override fun run() {
                    if (!launching || isDestroyed || isFinishing) return
                    if (probe.active || probe.status!="Ready" || SystemClock.elapsedRealtime()-launchAt>5000) {
                        if (!probe.active) launching=false
                        render()
                    } else main.postDelayed(this,100)
                }
                private val launchAt=SystemClock.elapsedRealtime()
            })
        }.onFailure { probe.stop("Could not start sharing. Try again with Satark visible.") }
    }

    private fun stopCapture() {
        stopService(Intent(this,ChatProbeService::class.java))
    }

    private fun matchesCurrent():Boolean {
        val expected=candidate ?: return false
        val current=ChatInvite.current(this) ?: return false
        return expected.app==current.app && expected.sender==current.sender && expected.run==current.run
    }

    override fun onSaveInstanceState(out:Bundle) {
        super.onSaveInstanceState(out)
        out.putBoolean("waiting",waiting)
        out.putBoolean("notifications",requestingNotifications)
        out.putBoolean("usage",requestingUsage)
        out.putLong("since",since)
        out.putBoolean("review",reviewRequested)
        out.putBoolean("hindi",useHindi)
        out.putString("peer",candidate?.sender?.toString())
        out.putString("run",candidate?.run)
        out.putString("app",candidate?.app)
    }

    override fun onRequestPermissionsResult(code:Int,permissions:Array<String>,grants:IntArray) {
        super.onRequestPermissionsResult(code,permissions,grants)
        if (code!=81 || !requestingNotifications) return
        requestingNotifications=false
        if (grants.firstOrNull()==PackageManager.PERMISSION_GRANTED) begin()
        else probe.stop("Allow notifications so you can stop sharing at any time.")
    }

    override fun onResume() {
        super.onResume()
        if (requestingUsage) {
            requestingUsage=false
            if (ChatProbeService.allowed(this)) begin()
        }
        tick.run()
    }
    override fun onPause() { main.removeCallbacks(tick); super.onPause() }
    override fun onDestroy() {
        main.removeCallbacksAndMessages(null)
        if (isFinishing || testing) probe.leaveScreen(testing)
        super.onDestroy()
    }
}
