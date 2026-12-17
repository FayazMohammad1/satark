package org.satark.satark_mobile

import android.content.Context
import android.content.pm.LauncherApps
import java.time.Instant
import java.util.UUID

/** Keep package names on the phone. Only an explicitly requested label can leave it. */
internal object AppRequests {
    private val directive = Regex("""(?i)\b(?:open|opne|launch|start|switch to|go to|move to|join me on|come to|message me on|use)\s+(?:(?:the|your)\s+)?""")
    private val negative = Regex("""(?i)\b(?:never|not|don't|dont|avoid|do not|don’t)\b""")
    private val names = mapOf("org.telegram.messenger" to "Telegram",
        "org.telegram.messenger.web" to "Telegram", "org.thunderdog.challegram" to "Telegram X",
        "com.skype.raider" to "Skype", "com.phonepe.app" to "PhonePe",
        "com.google.android.apps.nbu.paisa.user" to "Google Pay", "com.whatsapp" to "WhatsApp")
    data class Request(val id: UUID, val peer: UUID, val at: Instant, val label: String, val packages: Set<String>)
    private val pending = mutableListOf<Request>()
    fun clear() = pending.clear()

    fun target(text: String, labels: Map<String,String>): String? {
        if (negative.containsMatchIn(text)) return null
        val tail = text.substring(directive.find(text)?.range?.last?.plus(1) ?: return null)
            .replaceFirst(Regex("""(?i)^gpay\b"""), "Google Pay")
            .replaceFirst(Regex("""(?i)^phone pe\b"""), "PhonePe")
        return labels.values.filter { it.matches(Regex("[A-Za-z][A-Za-z0-9 +.-]{1,39}")) &&
            tail.startsWith(it,true) && tail.getOrNull(it.length)?.isLetterOrDigit()!=true }
            .maxByOrNull { it.length }
    }

    fun record(context: Context, id: UUID, peer: UUID, at: Instant, text: String, payment: Boolean): String? {
        pending.firstOrNull { it.id==id }?.let { return it.label }
        pending.removeAll { it.at < at.minusSeconds(300) }
        val line = text.take(500)
        if (!directive.containsMatchIn(line) && !payment) return null
        val labels = if (!directive.containsMatchIn(line)) names else runCatching {
            context.getSystemService(LauncherApps::class.java)
                .getActivityList(null,android.os.Process.myUserHandle())
                .associate { it.componentName.packageName to it.label.toString() } + names
        }.getOrDefault(names)
        val label = target(line,labels) ?: if (payment && !negative.containsMatchIn(line)) "payment app" else return null
        pending.add(Request(id,peer,at,label,labels.filterValues { it==label }.keys))
        if (pending.size>24) pending.removeAt(0)
        return label
    }

    fun match(pkg: String, payment: Boolean, at: Instant): Request? =
        pending.filter { it.at in at.minusSeconds(300)..at &&
            (pkg in it.packages || (payment && it.label=="payment app")) }.maxByOrNull { it.at }
}
