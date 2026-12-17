package org.satark.satark_mobile

import java.net.IDN
import java.util.UUID

/** No link is opened, resolved, logged or sent for classification. */
internal object Protection {
    private val links = Regex("""(?i)(?:https?://|www\.)[^\s<>]+|(?<![\w@])(?:[\p{L}\d-]{1,63}\.)+[a-z]{2,24}\b(?:[/#?][^\s<>]*)?""")
    private val shorteners = setOf("bit.ly","t.co","tinyurl.com","cutt.ly","shorturl.at","is.gd","rb.gy","rebrand.ly","goo.gl")
    private val domains = setOf("sbi.co.in","onlinesbi.sbi","hdfcbank.com","icicibank.com","axisbank.com","rbi.org.in","gov.in","nic.in","bank.sbi","sbi.bank.in","hdfc.bank.in","icici.bank.in","axis.bank.in")
    private val brand = Regex("""sbi|hdfc|icici|axisbank|uidai|gov[.-]in|aadhaar|income.?tax|india[.-]gov|rbi[.-]""")
    private val secret = Regex("""(?i)\b(?:otp|one[ -]time (?:code|password)|verification code|pin|password|passcode|cvv|card (?:details|number)|aadhaar|aadhar|pan (?:card|number)|bank (?:login|credentials))\b|ओटीपी|ఓటీపీ""")
    private val request = Regex("""(?i)\b(?:send|tell|give|forward|show|read|share|provide|enter|type|confirm|need|what is|what's|verify|reveal|batao|bhejo)\b|बताओ|भेजो|పంపండి|చెప్పండి""")
    private val safety = Regex("""(?i)\b(?:never|do not|don't|dont|must not|avoid)\s+(?:ever\s+)?(?:send|give|tell|share|reveal|install|open|enter|provide|forward)\b""")
    private val access = Regex("""(?i)\b(?:(?:share|show|cast|broadcast|mirror) (?:your |the |my )?screen|(?:enable|start|allow|turn on) (?:remote (?:access|control)|screen[ -]?sharing)|(?:install|open|download|run|use|start) .{0,24}(?:anydesk|teamviewer|quicksupport|rustdesk|airdroid))\b""")
    private val verification = Regex("""(?i)\b(?:otp|one[ -]time (?:code|password)|verification code)\b|ओटीपी|ఓటీపీ""")
    private val digits = Regex("""(?<!\p{Nd})\p{Nd}{4,8}(?!\p{Nd})""")
    fun verificationNotice(text: String) = verification.containsMatchIn(text) && digits.containsMatchIn(text) &&
        !request.containsMatchIn(safety.split(text,limit=2).first())

    fun canonical(number: String): String = when {
        number.matches(Regex("[6-9][0-9]{9}")) -> "+91$number"
        number.matches(Regex("0[6-9][0-9]{9}")) -> "+91"+number.drop(1)
        number.matches(Regex("91[6-9][0-9]{9}")) -> "+$number"
        else -> number
    }

    fun tags(text: String, flagged: Set<String> = emptySet()): Set<String> = buildSet {
        val line = text.take(4096)
        for (match in links.findAll(line)) {
            add("link")
            val url = match.value.lowercase().trimEnd('.',',',')')
            val authority = url.substringAfter("://").substringBefore('/').substringBefore('?').substringBefore('#')
            val host = runCatching { IDN.toASCII(authority.substringAfterLast('@').substringBefore(':')) }.getOrDefault("")
                .removePrefix("www.").trimEnd('.')
            val official = domains.any { host == it || host.endsWith(".$it") }
            if (host in flagged) add("suspect")
            if (host in shorteners) add("short")
            if (url.substringBefore('?').substringBefore('#').endsWith(".apk")) add("apk")
            if ('@' in authority || "xn--" in host || host.matches(Regex("""(?:\d+\.){3}\d+""")) ||
                !official && (brand.containsMatchIn(host.replace('1','i').replace('0','o')) ||
                    Regex("""kyc|verify.account|account.verify|bank.login|netbanking""").containsMatchIn(url))) add("suspect")
        }
        for (part in line.split(Regex("""[.!?;\n]"""))) {
            if (safety.containsMatchIn(part)) continue
            if (access.containsMatchIn(part)) add("access")
            if (secret.containsMatchIn(part) && request.containsMatchIn(part)) add("secret")
        }
    }

    fun caution(tags: Set<String>) = when {
        "secret" in tags -> "secret"
        "access" in tags -> "access"
        tags.any { it in setOf("short","apk","suspect") } -> "link"
        else -> null
    }

    fun preview(text: String, reply: Boolean): String {
        val input = text.take(4096)
        // Preserve a claim about an identity document without sharing a value or credential request.
        val raw = if (!reply && input.none(Char::isDigit) && !request.containsMatchIn(input))
            input.replace(Regex("""(?i)\baadha{1,2}r\b"""),"identity document") else input
        if (verificationNotice(raw)) return "[verification notice omitted]"
        if (secret.containsMatchIn(raw)) {
            if (reply) return "[sensitive reply omitted]"
            if (safety.containsMatchIn(raw)) return "[safety advice concerning private details]"
            return "[sensitive message omitted]"
        }
        return raw.replace(links,"[link]").replace(Regex("""[\w.+-]+@[\w.-]+"""),"[private]")
            .replace(Regex("""(?i)\b[a-z]{5}\d{4}[a-z]\b"""),"[private]").take(600)
            .replace(Regex("""\p{Nd}+"""),"[number]").replace(Regex("""[\r\n]+""")," ")
    }

    fun remoteApp(app: String) = app in setOf("com.anydesk.anydeskandroid","com.teamviewer.quicksupport.market",
        "com.teamviewer.host.market","com.teamviewer.teamviewer.market.mobile","com.carriez.flutter_hbb",
        "com.sand.airdroid","com.sand.airmirror")
}

/** A notification update may replay the same messages several times. */
internal class CautionHistory {
    private val seen = linkedSetOf<UUID>()
    private val last = mutableMapOf<String,Long>()
    fun clear() { seen.clear(); last.clear() }
    fun allow(id: UUID, type: String, now: Long): Boolean {
        if (!seen.add(id)) return false
        if (seen.size > 240) seen.remove(seen.first())
        if (now - (last[type] ?: -60000L) < 30000L) return false
        last[type] = now
        return true
    }
}
