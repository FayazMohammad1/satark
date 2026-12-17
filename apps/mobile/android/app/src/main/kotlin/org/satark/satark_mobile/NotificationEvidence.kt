package org.satark.satark_mobile

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.ContactsContract
import java.util.UUID

internal object NotificationEvidence {
    private val phone = Regex("""\+?[0-9][0-9 ().-]{4,}[0-9]""")
    private val rules = linkedMapOf(
        "authority" to Regex("""\b(police officer|cyber cell|kyc desk|bank verification team|investigation bureau)\b""", RegexOption.IGNORE_CASE),
        "fear_or_reward" to Regex("""\b(arrest|warrant|frozen|suspended|double your money|guaranteed returns)\b""", RegexOption.IGNORE_CASE),
        "isolation" to Regex("""\b(keep (this|it) (secret|private|confidential)|tell no one|do not tell|stay on (the|this) call|between us)\b""", RegexOption.IGNORE_CASE),
        "payment_ask" to Regex("""\b((send|transfer|pay|deposit|remit) (the |your |a )?(money|funds|fee|amount|rupees)|pay now|make a payment)\b""", RegexOption.IGNORE_CASE)
    )

    fun timelineTags(text: CharSequence?, flagged: Set<String> = emptySet()): String {
        val line = text?.take(4096)?.toString()?.lowercase().orEmpty()
        return buildList {
            if ("cyber cell" in line && ("i am" in line || "from" in line || "this is" in line)) add("cyber")
            if ("skype" in line) add("skype")
            if ("video call" in line) add("video")
            addAll(Protection.tags(line,flagged))
        }.joinToString(",")
    }

    fun cues(text: CharSequence?): List<String> {
        val preview = text?.take(4096)?.toString() ?: return emptyList()
        return rules.filterValues { it.containsMatchIn(preview) }.keys.toList()
    }

    fun replyCue(text: CharSequence?): String {
        val preview = text?.take(4096)?.toString()?.lowercase().orEmpty()
        return when {
            Regex("""\bi (won't|will not|refuse to) (pay|send|transfer)\b""").containsMatchIn(preview) -> "reply_declined"
            Regex("""\bi (will|can) (pay|send money|transfer the money)\b""").containsMatchIn(preview) -> "reply_intent"
            else -> "reply"
        }
    }

    fun number(value: String?): String? {
        val raw = value?.trim()?.removePrefix("tel:")?.removeSuffix("@s.whatsapp.net") ?: return null
        if (!phone.matches(raw)) return null
        return raw.filter { it.isDigit() || it == '+' }.takeIf { it.count(Char::isDigit) in 7..15 }
    }

    fun unsavedRef(context: Context, number: String?): UUID? {
        if (number == null || context.checkSelfPermission(Manifest.permission.READ_CONTACTS) != PackageManager.PERMISSION_GRANTED) return null
        val lookup = Uri.withAppendedPath(ContactsContract.PhoneLookup.CONTENT_FILTER_URI, Uri.encode(number))
        val saved = try {
            context.contentResolver.query(lookup, arrayOf(ContactsContract.PhoneLookup._ID), null, null, null)
                ?.use { it.moveToFirst() } ?: return null
        } catch (_: SecurityException) { return null }
        if (saved) return null
        val prefs = context.getSharedPreferences("signal_debug", Context.MODE_PRIVATE)
        val salt = prefs.getString("senderSalt", null) ?: UUID.randomUUID().toString().also {
            prefs.edit().putString("senderSalt", it).apply()
        }
        return UUID.nameUUIDFromBytes("$salt:${Protection.canonical(number)}".toByteArray())
    }
}
