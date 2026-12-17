package org.satark.satark_mobile

import java.time.Instant
import java.util.UUID

internal object CloudReview {
    private data class Turn(val id: UUID, val sender: UUID?, val time: Instant, val line: String, val contact: Boolean, val tags: Set<String>)
    private val turns = mutableListOf<Turn>()

    fun clear() = turns.clear()

    fun paymentPeer(time: Instant): UUID? = turns.lastOrNull {
        it.contact && it.time in time.minusSeconds(300)..time
    }?.sender

    fun whatsappMessages(sender: UUID, time: Instant):List<Pair<Boolean,String>> =
        turns.filter { it.sender==sender && it.time in time.minusSeconds(1800)..time && "wa" in it.tags }
            .map { it.line.startsWith("Citizen:") to it.line.substringAfter(": ").replaceFirst(Regex("""^\[WhatsApp[^]]*] """),"") }

    fun peerFor(call: UUID): UUID? = turns.firstOrNull { it.id==call && it.contact }?.sender

    fun related(time: Instant, tag: String): UUID? {
        val peer = paymentPeer(time) ?: return null
        return peer.takeIf { turns.any { it.sender == peer && tag in it.tags && it.time in time.minusSeconds(300)..time } }
    }

    fun context(id: UUID, sender: UUID?, time: Instant, kind: String, category: String,
                text: String?, reply: Boolean, detail: String? = null, screenOrder: List<Pair<Boolean,String>> = emptyList()): String? {
        val payment = kind == "app_foreground" && category == "payment"
        val remote = kind == "app_foreground" && detail == "remote"
        val code = kind == "verification_event"
        val requested = kind=="app_foreground" && detail?.startsWith("opened:")==true
        val finalReview = kind=="screen_share"
        if (finalReview) {
            if (sender==null || screenOrder.isEmpty()) return null
            val protect=related(time,"secret")==sender || screenOrder.any { !it.first && it.second.contains("[sensitive") }
            val filtered=screenOrder.takeLast(20).map { (mine,text) ->
                val body=if (mine && protect) "[sensitive reply omitted]" else Protection.preview(text,mine)
                (if (mine) "Citizen: " else "Sender: ") + body
            }
            return "WhatsApp screen reading. Wording and speakers estimated. Unsaved sender.\n" +
                filtered.joinToString("\n").take(15800)
        }
        val auxiliary = payment || remote || code || requested
        if (!auxiliary && kind !in setOf("notification_call","unknown_call","notification_event","call_state")) return null
        turns.removeAll { it.time < time.minusSeconds(1800) }
        val tags = detail.orEmpty().split(",").toSet()
        val peer = when {
            requested -> sender
            remote -> related(time,"access")
            code -> related(time,"secret")
            payment -> paymentPeer(time)
            else -> sender
        }
        val line = when {
            peer == null -> ""
            requested -> "Requested app opened: " + detail!!.substringAfter(":") + ". No transaction confirmed."
            remote -> "Remote support app opened. Screen sharing unconfirmed."
            code -> "Verification notification arrived. No evidence of sharing."
            payment -> "Payment app opened. No transaction confirmed."
            kind == "unknown_call" -> "Incoming cellular call. No speech available."
            kind == "notification_call" -> "WhatsApp call notification appeared. No speech available."
            kind == "call_state" -> {
                val seconds = detail?.substringAfter('_')?.toIntOrNull()?.coerceIn(0,99999) ?: 0
                when (detail?.substringBefore('_')) {
                    "connected" -> "Cellular line active."
                    "ended" -> "Cellular line idle after $seconds seconds."
                    "cell" -> "Cellular line still active after $seconds seconds."
                    "removed" -> "WhatsApp call notification cleared after $seconds seconds."
                    else -> "WhatsApp call notification present for $seconds seconds."
                }
            }
            else -> {
                val hidden = reply && turns.any { it.sender==peer && "secret" in it.tags && it.time in time.minusSeconds(300)..time }
                val preview = if (hidden) "[sensitive reply omitted]" else Protection.preview(text.orEmpty(),reply)
                val facts = listOfNotNull(
                    if ("sms" in tags) "SMS" else if ("wa" in tags) "WhatsApp" else if ("tg" in tags) "Telegram" else null,
                    if ("screen" in tags) "screen reading, wording and direction estimated" else null,
                    if ("access" in tags) "remote support or screen sharing request" else null,
                    if ("secret" in tags) "sensitive credentials requested" else null,
                    if ("apk" in tags) "installer link" else null,
                    if ("short" in tags) "shortened URL" else null,
                    if ("suspect" in tags) "possible misleading domain" else null)
                if (preview.isBlank()) "" else (if (reply) "Citizen: " else "Sender: ") +
                    (if (facts.isEmpty()) "" else facts.joinToString(", ","[","] ")) + preview

            }
        }
        if (turns.any { it.id == id }) return null
        turns.add(Turn(id, peer, time, line, !auxiliary, tags))
        turns.sortBy { it.time }
        if (turns.size > 240) turns.removeAt(0)
        if (peer == null || line.isBlank()) return null
        val recent = turns.filter { it.sender == peer && it.time <= time && it.line.isNotBlank() }
        // Retain message evidence even when a long call produces many state changes.
        val messages = recent.filter { it.line.startsWith("Sender:") || it.line.startsWith("Citizen:") }.takeLast(20)
        val urgentSms = "sms" in tags && !reply && tags.any { it in setOf("access","secret","apk","suspect","pressure") }
        if (!requested && !urgentSms && messages.filter { it.line.startsWith("Sender:") }.distinctBy { it.time }.size < 2) return null
        val activity = recent.filterNot { it.line.startsWith("Sender:") || it.line.startsWith("Citizen:") }.takeLast(8)
        // The alerting notification often arrived before OCR found older messages.
        // Reorder only existing, already privacy-filtered lines in the model input.
        val chronological=(messages + activity).sortedBy { it.time }
        val remaining=messages.filter { "wa" in it.tags }.toMutableList()
        val ordered=screenOrder.asReversed().mapNotNull { (mine,text) ->
            val index=remaining.indexOfLast {
                it.line.startsWith("Citizen:")==mine && it.line.substringAfter("] ")==text
            }
            if (index<0) null else remaining.removeAt(index)
        }.asReversed()
        val ids=ordered.map { it.id }.toSet()
        val iterator=ordered.iterator()
        return "Unsaved sender. Activity is context only. No call audio.\n" +
            chronological.joinToString("\n") { if (it.id in ids) iterator.next().line else it.line }.take(15800)
    }
}
