package org.satark.satark_mobile

import android.app.Notification
import android.os.Build
import android.provider.Telephony
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import java.time.Instant
import java.util.UUID

class SatarkNotificationListenerService : NotificationListenerService() {
    // Optional exact-host reputation list supplied by the build operator.
    private val flagged by lazy {
        runCatching {
            assets.open("flagged-hosts.txt").bufferedReader().useLines { lines ->
                lines.map { it.trim().lowercase().removePrefix("www.") }
                    .filter { it.isNotEmpty() && !it.startsWith("#") }.toSet()
            }
        }.getOrDefault(emptySet())
    }

    private data class CallNotice(val sender: UUID, val started: Long, val run: String?, val id: UUID)
    private val notices = mutableMapOf<String,CallNotice>()

    override fun onNotificationRemoved(sbn: StatusBarNotification) {
        val notice = notices.remove(sbn.key) ?: return
        val prefs = getSharedPreferences("signal_debug", MODE_PRIVATE)
        if (notice.run != prefs.getString("runId",null)) return
        CallActivity.end(notice.id)
        CallCheckService.ended(this,notice.id)
        val seconds = ((System.currentTimeMillis() - notice.started) / 1000).coerceIn(0,99999)
        SignalDelivery.send(this,"call_state","notification_listener","messaging",
            notice.sender,detail="removed_$seconds")
    }

    override fun onNotificationPosted(sbn: StatusBarNotification) {
        val prefs = getSharedPreferences("signal_debug", MODE_PRIVATE)
        if (!prefs.getBoolean("monitoring", false)) return
        val app = sbn.packageName
        val channel = when (app) {
            "com.whatsapp","com.whatsapp.w4b" -> "wa"
            "org.telegram.messenger","org.telegram.messenger.web" -> "tg"
            Telephony.Sms.getDefaultSmsPackage(this) -> "sms"
            else -> return
        }
        val note = sbn.notification
        if (note.flags and Notification.FLAG_GROUP_SUMMARY != 0) return
        val extras = note.extras
        val title = extras.getCharSequence(Notification.EXTRA_TITLE)?.toString()
        val number = NotificationEvidence.number(title) ?: if (channel=="sms") {
            // Some SMS apps put a display label in the title and tel: in the person metadata.
            @Suppress("DEPRECATION")
            val people = extras.getStringArray(Notification.EXTRA_PEOPLE).orEmpty()
            people.mapNotNull { NotificationEvidence.number(it) }.distinct().singleOrNull()
        } else null
        prefs.edit().putString("last_notification_package", app)
            .putInt("notification_count", prefs.getInt("notification_count", 0) + 1).apply()
        val since = maxOf(prefs.getLong("monitoringSince", 0L), System.currentTimeMillis() - 300_000)
        fun deliver(kind: String, phone: String?, time: Long, text: CharSequence?, reply: Boolean = false) {
            if (time < since || time > System.currentTimeMillis() + 2000) return
            val eventTime = Instant.ofEpochMilli(time)
            if (channel == "sms" && !reply && kind == "notification_event" &&
                Protection.verificationNotice(text?.take(4096)?.toString().orEmpty())) {
                // Discard the message body and service identity, even when no peer qualifies.
                if (prefs.getBoolean("cloudReview",false) && CloudReview.related(eventTime,"secret") != null) {
                    SignalDelivery.send(this,"verification_event","notification_listener","other",
                        observedAt=eventTime,signalId=UUID.nameUUIDFromBytes("verification:$time".toByteArray()))
                }
                return
            }
            val ref = NotificationEvidence.unsavedRef(this, phone)
            if (kind == "notification_call" && ref != null) {
                val run = prefs.getString("runId",null)
                if (notices[sbn.key]?.run == run && notices[sbn.key]?.sender == ref) return

            }
            if (channel=="wa" && ref!=null && kind=="notification_event" && !reply) {
                ChatInvite.received(this,app,ref,time)
            }
            val cues = if (ref == null) emptyList() else if (reply) listOf(NotificationEvidence.replyCue(text)) else NotificationEvidence.cues(text)
            val observation = when {
                phone == null -> "Number unavailable in preview"
                checkSelfPermission(android.Manifest.permission.READ_CONTACTS) != android.content.pm.PackageManager.PERMISSION_GRANTED -> "Contact lookup unavailable"
                ref == null -> "Saved number or lookup unavailable"
                cues.isEmpty() -> "Unsaved number · no matching conversation cue"
                else -> "Unsaved number · " + cues.joinToString(", ")
            }
            prefs.edit().putString("lastPreview", observation).apply()
            // Notification updates replay history. Keep the original event id across those updates.
            val id = UUID.nameUUIDFromBytes("${sbn.key}|$ref|$kind|$time|$reply|${cues.joinToString()}".toByteArray())
            val detail = if (ref != null && kind == "notification_event") {
                val tags = if (reply) "" else NotificationEvidence.timelineTags(text,flagged)
                if (time >= System.currentTimeMillis()-30000) {
                    Protection.caution(tags.split(",").toSet())?.let { SignalDelivery.caution(this,id,it) }
                }
                listOf(channel,tags,if (channel=="sms" && !reply && cues.any { it=="payment_ask" || it=="fear_or_reward" }) "pressure" else "").filter { it.isNotEmpty() }.joinToString(",")
            } else null
            SignalDelivery.send(this,kind,"notification_listener","messaging",ref,cues,Instant.ofEpochMilli(time),
                id,text?.toString(),reply,detail)
            if (kind == "notification_call" && ref != null) {
                notices[sbn.key]?.let { CallActivity.end(it.id) }
                CallActivity.watch(this,id,ref,false)
                notices[sbn.key] = CallNotice(ref,time,prefs.getString("runId",null),id)
                CallCheckService.offer(this,id,false)
            }
        }
        if (note.category == Notification.CATEGORY_CALL) {
            if (channel != "wa") return
            val caller = if (Build.VERSION.SDK_INT >= 31) {
                @Suppress("DEPRECATION")
                extras.getParcelable<android.app.Person>(Notification.EXTRA_CALL_PERSON)
            } else null
            deliver("notification_call", NotificationEvidence.number(caller?.uri)
                ?: NotificationEvidence.number(caller?.name?.toString()) ?: number, sbn.postTime, null)
            return
        }
        if (Build.VERSION.SDK_INT >= 28) {
            val style = androidx.core.app.NotificationCompat.MessagingStyle.extractMessagingStyleFromNotification(note)
            if (style != null) {
                if (style.isGroupConversation) return
                val messages = style.messages
                val peer = messages.asReversed().firstNotNullOfOrNull { message ->
                    val sender = message.person ?: return@firstNotNullOfOrNull null
                    NotificationEvidence.number(sender.uri) ?: NotificationEvidence.number(sender.name?.toString())
                } ?: number
                for (message in messages) {
                    val person = message.person
                    val from = NotificationEvidence.number(person?.uri) ?: NotificationEvidence.number(person?.name?.toString()) ?: peer
                    deliver("notification_event", from, message.timestamp, message.text, person == null || person == style.user)
                }
                if (messages.isNotEmpty()) return
            }
        }
        if (note.category == Notification.CATEGORY_MESSAGE || number != null) {
            deliver("notification_event", number, sbn.postTime,
                extras.getCharSequence(Notification.EXTRA_BIG_TEXT) ?: extras.getCharSequence(Notification.EXTRA_TEXT))
        }
    }
}
