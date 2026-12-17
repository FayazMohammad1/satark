package org.satark.satark_mobile

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.speech.tts.TextToSpeech
import java.util.Locale
import java.net.HttpURLConnection
import java.net.URL
import java.time.Instant
import java.util.UUID
import org.json.JSONObject

internal object SignalDelivery {
    private const val channel = "satark-monitor"
    private const val notificationId = 3141

    fun ensureChannel(context: Context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val manager = context.getSystemService(NotificationManager::class.java)
            manager.createNotificationChannel(NotificationChannel(
                channel, "Satark signal monitoring", NotificationManager.IMPORTANCE_LOW
            ).apply { description = "Shows when optional signal monitoring is active." })
        }
    }

    fun ongoing(context: Context): Notification {
        ensureChannel(context)
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            Notification.Builder(context, channel)
                .setSmallIcon(R.drawable.ic_satark)
                .setContentTitle("Satark monitoring is on")
                .setContentText("Checking message previews for payment pressure.")
                .setOngoing(true).build()
        } else {
            @Suppress("DEPRECATION")
            Notification.Builder(context)
                .setSmallIcon(R.drawable.ic_satark)
                .setContentTitle("Satark monitoring is on")
                .setContentText("Checking message previews for payment pressure.")
                .setOngoing(true).build()
        }
    }

    private val sender = java.util.concurrent.Executors.newSingleThreadExecutor()

    private val history = CautionHistory()
    private data class RecentRisk(val peer: UUID, val at: Instant, val signal: UUID, val run: String)
    @Volatile private var risk: RecentRisk? = null
    private var lastPayment: Instant? = null

    fun clear() {
        history.clear()
        AppRequests.clear()
        risk = null
        lastPayment = null
        PaymentBanner.clear()
    }

    fun caution(context: Context, id: UUID, type: String) {
        if (history.allow(id,type,android.os.SystemClock.elapsedRealtime())) {
            warn(context,"",type=type)
        }
    }

    fun reviewedCall(context: Context, call: String?, signal: String?) {
        val prefs = context.getSharedPreferences("signal_debug",0)
        if (call==null || signal==null || !prefs.getBoolean("monitoring",false)) return
        val run = prefs.getString("runId",null) ?: return
        val peer = CloudReview.peerFor(UUID.fromString(call)) ?: return
        if (peer==CloudReview.paymentPeer(Instant.now())) risk=RecentRisk(peer,Instant.now(),UUID.fromString(signal),run)
    }

    fun paymentOpened(context: Context, at: Instant) {
        val previous = risk ?: return
        val prefs = context.getSharedPreferences("signal_debug",0)
        if (previous.run != prefs.getString("runId",null) || !prefs.getBoolean("monitoring",false)) return
        if (previous.at in at.minusSeconds(300)..at && CloudReview.paymentPeer(at)==previous.peer &&
            at >= Instant.now().minusSeconds(10) && lastPayment?.isAfter(at.minusSeconds(30))!=true) {
            lastPayment = at
            warn(context,"",previous.signal.toString(),"payment")
        }
    }

    fun send(context: Context, kind: String, source: String, category: String,
             senderRef: UUID? = null, cues: List<String> = emptyList(), observedAt: Instant = Instant.now(),
             signalId: UUID = UUID.randomUUID(), preview: String? = null, reply: Boolean = false, detail: String? = null, assess: Boolean = true,
             screenOrder: List<Pair<Boolean,String>> = emptyList(),
             requested: AppRequests.Request? = null,
             onAssessment: ((String, Boolean) -> Unit)? = null) {
        val prefs = context.getSharedPreferences("signal_debug", Context.MODE_PRIVATE)
        if (!prefs.getBoolean("monitoring", false)) return
        val runId = prefs.getString("runId", null) ?: return
        val cloud = prefs.getBoolean("cloudReview",false)
        val target = if (kind=="notification_event" && !reply && senderRef!=null &&
            source=="notification_listener" && !preview.isNullOrBlank())
            AppRequests.record(context,signalId,senderRef,observedAt,preview,"payment_ask" in cues) else null
        val linked = requested!=null || kind=="verification_event" || detail=="remote" || category=="payment"
        val peer = requested?.peer ?: if (linked && cloud) CloudReview.paymentPeer(observedAt) else senderRef
        if ((kind=="verification_event" || detail=="remote") && peer==null) return
        val review = if (cloud) CloudReview.context(signalId,requested?.peer ?: senderRef,observedAt,kind,category,preview,reply,detail,screenOrder) else null
        val body = JSONObject()
            .put("reviewText",if (assess) review else null)
            .put("contextSender",if (linked) peer?.toString() else null)
            .put("detail",if (target==null) detail else "$detail,request:$target")
            .put("reply",reply)
            .put("signalId", signalId.toString())
            .put("senderRef", senderRef?.toString())
            .put("cues", org.json.JSONArray(if (cloud) emptyList<String>() else cues))
            .put("kind", kind)
            .put("source", source)
            .put("observedAt", observedAt.toString())
            .put("riskScore", 0)
            .put("appCategory", category)
            .toString()
        fun active() = cloud == prefs.getBoolean("cloudReview",false) && prefs.getBoolean("monitoring", false) && prefs.getString("runId", null) == runId
        fun failed(message:String) {
            if (onAssessment!=null) Handler(Looper.getMainLooper()).post {
                if (active()) onAssessment(message,false)
            }
        }
        sender.execute {
            for (attempt in 1..3) {
                if (!active()) return@execute
                try {
                    val credentials = DeviceCredentialStore.get(context) ?: run {
                        failed("Pair this phone again to check the chat")
                        return@execute
                    }
                    val (status, response) = post(credentials, body)
                    if (!active()) return@execute
                    if (status in 200..299) {
                        val result = JSONObject(response)
                        if (onAssessment!=null) {
                            val status=when {
                                result.optString("reason").startsWith("Assessment unavailable") -> "AI unavailable"
                                !result.optString("reason").startsWith("Context assessment") -> "Waiting for more distinct incoming messages"
                                else -> "AI risk ${result.getInt("riskScore")}/100" +
                                    " · ${review.orEmpty().lines().count { it.startsWith("Sender:") }} incoming" +
                                    " · ${review.orEmpty().lines().count { it.startsWith("Citizen:") }} replies" +
                                    if (result.optBoolean("warning")) " · warning issued" else ""
                            }
                            Handler(Looper.getMainLooper()).post { if (active()) onAssessment(status,result.optBoolean("warning")) }
                        }
                        val receipt = "$observedAt · $kind · $category · " +
                            if (result.optString("reason").startsWith("Assessment unavailable")) "AI unavailable" else "score " + result.getInt("riskScore")
                        prefs.edit().putString("delivery", receipt).apply()
                        if (cloud && peer != null && result.getInt("riskScore")>=60 && result.optBoolean("warning")) {
                            risk = RecentRisk(peer,observedAt,signalId,runId)
                        } else if (review!=null && result.getInt("riskScore")<60 && peer==risk?.peer &&
                            result.optString("reason").startsWith("Context assessment")) risk=null
                        if (result.optBoolean("warning")) {
                            val recent = prefs.getString("warningIds", "").orEmpty().split(",").takeLast(63)
                            if (signalId.toString() !in recent) {
                                prefs.edit().putString("warningIds", (recent + signalId.toString()).joinToString(",")).apply()
                                Handler(Looper.getMainLooper()).post {
                                    if (active() && (category!="payment" || lastPayment != observedAt)) {
                                        warn(context,result.getString("reason"),signalId.toString(),
                                            if (category=="payment") "payment" else "risk")
                                    }
                                }
                            }
                        }
                        return@execute
                    }
                    prefs.edit().putString("delivery", "$observedAt · $kind · HTTP $status").apply()
                    if (review != null || (status < 500 && status != 429)) {
                        failed(if (status==409) "Could not match the recent notification" else "Review unavailable · HTTP $status")
                        return@execute
                    }
                } catch (_: java.io.IOException) {
                    if (active()) prefs.edit().putString("delivery", "$observedAt · $kind · delivery failed").apply()
                    if (review != null) {
                        failed("Review unavailable · check the server connection")
                        return@execute
                    }
                } catch (_: Exception) {
                    failed("Review unavailable · check pairing and server")
                    if (active()) prefs.edit().putString("delivery", "$observedAt · $kind · invalid response or credential").apply()
                    return@execute
                }
                if (attempt < 3) Thread.sleep(attempt * 1000L)
            }
            failed("Review unavailable · check the server connection")
        }
    }

    fun post(credentials: Pair<String, String>, body: String, route: String = "signals"): Pair<Int, String> {
        val connection = URL(credentials.first.trimEnd('/') + "/api/mobile/$route")
            .openConnection() as HttpURLConnection
        try {
            connection.instanceFollowRedirects = false
            connection.requestMethod = "POST"
            connection.connectTimeout = 5000
            connection.readTimeout = if (route == "call-clip") 225000 else 110000
            connection.doOutput = true
            connection.setRequestProperty("Content-Type", "application/json")
            connection.setRequestProperty("Authorization", "Bearer " + credentials.second)
            connection.outputStream.use { it.write(body.toByteArray()) }
            val status = connection.responseCode
            val stream = when {
                status in 200..299 -> connection.inputStream
                route == "call-clip" && status == 502 -> connection.errorStream
                else -> null
            }
            return status to stream?.bufferedReader()?.use { it.readText() }.orEmpty()
        } finally {
            connection.disconnect()
        }
    }

    fun warn(context: Context, reason: String, signal: String? = null, type: String = "risk") {
        val app = context.applicationContext
        val code = app.warningCode()
        val copy = Advice.forCode(code)
        val message = copy.message(type)
        if (type=="payment" && signal!=null) PaymentBanner.show(app,copy,WarningActivity.action(app,signal,type))
        val manager = context.getSystemService(NotificationManager::class.java)
        val builder = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            manager.createNotificationChannel(NotificationChannel(
                "satark-warnings", "Satark risk warnings", NotificationManager.IMPORTANCE_HIGH
            ))
            Notification.Builder(context, "satark-warnings")
        } else {
            @Suppress("DEPRECATION")
            Notification.Builder(context).setPriority(Notification.PRIORITY_HIGH)
        }
        val body = if (reason.isBlank()) message else "$message\n$reason"
        builder.setSmallIcon(R.drawable.ic_satark)
            .setContentTitle("Satark · "+copy.title)
            .setContentText(message)
            .setStyle(Notification.BigTextStyle().bigText(body))
            .setVisibility(Notification.VISIBILITY_PRIVATE)
            .setAutoCancel(signal==null)
        if (signal!=null) {
            val action = WarningActivity.action(app,signal,type)
            builder.setContentIntent(action).addAction(R.drawable.ic_satark,copy.respond,action)
        }
        manager.notify(if (signal==null) 3162 else notificationId,builder.build())
        if (app.getSharedPreferences("signal_debug",0).getBoolean("spoken_warnings",false)) {
            Handler(Looper.getMainLooper()).post {
                lateinit var speech: TextToSpeech
                speech = TextToSpeech(app) { status ->
                    if (status == TextToSpeech.SUCCESS) {
                        val available = speech.setLanguage(Locale(code,"IN")) >= 0
                        if (!available) speech.language = Locale.ENGLISH
                        speech.speak(if (available) message else Advice.forCode("en").message(type),
                            TextToSpeech.QUEUE_FLUSH,null,"satark-risk-warning")
                        Handler(Looper.getMainLooper()).postDelayed({ speech.shutdown() },15000)
                    } else speech.shutdown()
                }
            }
        }
    }
}
