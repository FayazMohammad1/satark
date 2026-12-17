package org.satark.satark_mobile

/** Bounded local preview. ChatSession handles separately consented reviews. */
internal class ChatProbe {
    companion object {
        const val LIMIT = 60000L
        const val RETAIN = 120000L
        const val SAMPLE = 5000L
        fun eligible(pkg: String?) = pkg=="com.whatsapp" || pkg=="com.whatsapp.w4b"
        fun preview(lines: List<String>): String = lines.asSequence()
            .map { Protection.preview(it,false).trim() }
            .filter { it.isNotBlank() }.take(24).joinToString("\n").take(1200)
    }

    fun finishCapture(reason:String, order:List<Pair<Boolean,String>>, submit:()->Unit) {
        if (!active) return
        stop(reason)
        if (reason !in setOf("Stopped","Android stopped sharing","One-minute check complete") ||
            latest.isBlank() || order.isEmpty()) return
        bubbles=order.takeLast(20).map { (mine,text) -> Bubble(if (mine) Side.ME else Side.THEM,text) }
        submit()
    }

    var assessment = ""
    var checks = 0
    var headers = 0
    var unchanged = 0
        private set
    var submitted = 0
    var lastGate = ""
    val summary get() = "Snapshots checked $checks · unchanged $unchanged\nRead $scans · numbers read $headers · submitted turns $submitted"
    fun received(value:ChatFrame,now:Long,review:()->Unit) {
        if (!active || now-started !in 0 until LIMIT) return
        // Local display is independent of the cloud identity gate.
        frame(value,now)
        review()
    }
    private val history = ChatHistory()
    private var localNumber: Int? = null
    var bubbles:List<Bubble> = emptyList()
        private set

    fun frame(value:ChatFrame,now:Long) {
        if (!active || now-started !in 0 until LIMIT) return
        if (value.number!=null) headers++
        if (value.bubbles.isEmpty()) {
            scans++
            status="No text in this frame · retaining last readable messages"
            return
        }
        val key=value.number?.hashCode()
        if (key==null || localNumber!=key) history.clear()
        localNumber=key
        val appended=history.append(value.bubbles)
        if (appended.isEmpty() && value.bubbles.any { fresh ->
                history.items.none { it.side==fresh.side && ChatLayout.alike(it.key,fresh.key) }
            }) {
            history.clear()
            history.append(value.bubbles)
        }
        bubbles=history.items.takeLast(24)
        recognized(bubbles.map { it.text },now)
    }

    var started = 0L
        private set
    var active = false
        private set
    var status = "Ready"
        private set
    var latest = ""
        private set
    var scans = 0
        private set
    var lastResult = 0L
        private set
    private var next = 0L
    private var lastFrame: Int? = null

    fun start(now: Long) {
        clear()
        active = true
        started = now
        status = "Open a test chat in WhatsApp"
    }

    fun sampling(now: Long, pkg: String?, visible: Boolean): Boolean {
        if (!active || now-started !in 0 until LIMIT || now < next) return false
        checks++
        if (!visible || !eligible(pkg)) {
            status = "Paused · waiting for visible WhatsApp"
            return false
        }
        next = now + SAMPLE
        return true
    }

    fun changed(hash: Int): Boolean {
        if (!active) return false
        if (hash == lastFrame) {
            unchanged++
            return false
        }
        lastFrame = hash
        return true
    }

    fun recognized(lines: List<String>, now: Long) {
        if (!active || now-started !in 0 until LIMIT) return
        scans++
        val result = preview(lines)
        if (result.isBlank()) {
            status = "No readable text · the window may be protected"
        } else {
            latest = result
            lastResult = now
            status = "Chat read · speaker labels are estimates"
        }
    }

    fun failed() {
        lastFrame = null
        status = "Could not read this frame. Retrying…"
    }

    // The foreground service owns a real share. Leaving the UI only cancels a local sample.
    fun leaveScreen(sample:Boolean) {
        if (sample) clear()
    }

    fun stop(message: String) {
        if (active && scans==0 && message!="Ready") {
            lastGate=when {
                lastGate.startsWith("Chat input") -> lastGate
                checks==0 -> "No shared frames reached Satark"
                status.startsWith("Paused") -> "WhatsApp was not detected in the foreground"
                else -> "No frame could be read"
            }
        }
        active = false
        status = message
    }

    fun diagnostics():String = "checks=$checks unchanged=$unchanged scans=$scans headers=$headers submitted=$submitted " +
        "status="+when {
            assessment.startsWith("AI risk") -> "scored"
            lastGate.contains("unreadable") -> "header"
            lastGate.contains("expired") -> "expired"
            lastGate.contains("differs") -> "sender"
            lastGate.startsWith("Chat input") -> "composer"
            scans==0 && checks==0 -> "no_frames"
            scans==0 -> "no_ocr"
            assessment.startsWith("Show") -> "notification"
            assessment.startsWith("Number matched") -> "more_messages"
            assessment.startsWith("Review unavailable") || assessment.startsWith("AI unavailable") -> "unavailable"
            submitted>0 -> "submitted"
            else -> "local"
        }

    fun expire(now: Long) {
        if (latest.isNotEmpty() && now-lastResult >= RETAIN) clear()
    }

    fun clear() {
        history.clear()
        checks=0
        unchanged=0
        headers=0
        submitted=0
        lastGate=""
        bubbles=emptyList()
        localNumber=null
        assessment=""
        latest = ""
        scans = 0
        next = 0
        lastFrame = null
        lastResult = 0
        stop("Ready")
    }
}
