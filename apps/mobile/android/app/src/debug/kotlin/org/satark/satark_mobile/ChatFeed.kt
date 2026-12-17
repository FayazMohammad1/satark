package org.satark.satark_mobile

import android.content.Context
import java.time.Instant

/** Require the matching notification inside this visible conversation before accepting new turns. */
internal class ChatFeed {
    private val history = ChatHistory()
    private val pending = mutableListOf<Bubble>()
    private var previous=emptyList<Pair<Boolean,String>>()
    val order get()=history.items.takeLast(20).map { (it.side==Side.ME) to it.text }
    private var anchored = false
    private var next = 0L
    val matched get() = anchored
    val waiting get() = pending.isNotEmpty() && anchored

    fun sync(known:List<Pair<Boolean,String>>) { previous=known }

    fun observe(visible:List<Bubble>, known:List<Pair<Boolean,String>>, now:Long):List<Bubble> {
        val reliable=visible.filter { it.side!=Side.UNKNOWN && it.key.length>=2 }
        if (!anchored) {
            val notification=known.lastOrNull { !it.first }?.second ?: return emptyList()
            val anchor=ChatLayout.key(notification)
            if (anchor.length<2 || notification.startsWith("[")) return emptyList()
            val start=reliable.indexOfLast { it.side==Side.THEM && ChatLayout.alike(it.key,anchor) }
            if (start<0) return emptyList()
            // The first matched frame can include important turns above the notification.
            anchored=true
        }
        pending.addAll(history.append(reliable))
        // Match each new notification to at most one occurrence, newest first.
        val overlap=(minOf(previous.size,known.size) downTo 0).first { previous.takeLast(it)==known.take(it) }
        for ((mine,text) in known.drop(overlap).asReversed()) {
            val key=ChatLayout.key(text)
            val index=pending.indexOfLast { mine==(it.side==Side.ME) && ChatLayout.alike(it.key,key) }
            if (index>=0) pending.removeAt(index)
        }
        previous=known
        if (now<next || pending.isEmpty()) return emptyList()
        if (known.filterNot { it.first }.map { it.second }.distinct().size<2 &&
            pending.none { it.side==Side.THEM }) return emptyList()
        next=now+ChatProbe.SAMPLE
        val result=pending.takeLast(20)
        pending.clear()
        return result
    }
}

internal class ChatSession(private val app:Context,private val match:ChatInvite.Match) {
    private val feed=ChatFeed()
    private var lastSeen=0L

    val waiting get()=feed.waiting
    var pendingFrame: ChatFrame?=null
        private set

    fun accept(frame:ChatFrame, pkg:String?, now:Long, probe:ChatProbe):Boolean {
        val current=ChatInvite.current(app)
        if (pkg!=match.app || current?.sender!=match.sender || current.run!=match.run || current.app!=match.app ||
            frame.number==null || NotificationEvidence.unsavedRef(app,frame.number)!=match.sender) {
            pendingFrame=null
            probe.lastGate=when {
                frame.number==null -> "AI paused · WhatsApp number unreadable. Keep the number visible at the top."
                current==null -> "AI paused · recent notification expired or monitoring is off."
                else -> "AI paused · number, account or WhatsApp app differs from the notification."
            }
            return false
        }
        probe.lastGate=""
        lastSeen=now
        pendingFrame=frame
        assess(probe,now)
        return true
    }

    fun assess(probe:ChatProbe,now:Long) {
        val frame=pendingFrame ?: return
        if (now-lastSeen>15000 || !probe.active) return
        val known=CloudReview.whatsappMessages(match.sender,Instant.now())
        feed.observe(frame.bubbles,known,now)
        probe.assessment=if (feed.matched) "Matched · automatic scoring when sharing ends"
            else "Show the original WhatsApp notification message in the open chat."
    }

    val order get()=feed.order
    fun ready() = feed.matched && pendingFrame!=null

    fun send(probe:ChatProbe) {
        val current=ChatInvite.current(app)
        val number=pendingFrame?.number
        if (!ready() || current?.sender!=match.sender || current.run!=match.run || current.app!=match.app ||
            NotificationEvidence.unsavedRef(app,number)!=match.sender) {
            probe.assessment="Chat or access changed. Start a new check."
            return
        }
        val started=probe.started
        probe.submitted=feed.order.size
        probe.assessment="Sending filtered chat to Gemini…"
        SignalDelivery.send(app,"screen_share","manual","messaging",match.sender,
            detail="wa,screen",screenOrder=feed.order) { result, warned ->
            if (probe.started==started && probe.latest.isNotBlank()) {
                probe.assessment=result
                app.getSharedPreferences("signal_debug",0).edit().putString("chatDiagnostics",probe.diagnostics()).apply()
                // High-risk results already have a warning with feedback actions.
                if (!warned) ChatProbeService.showResult(app,result)
            }
        }
    }
}
