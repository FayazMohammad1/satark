package org.satark.satark_mobile

/** Coordinates are in the shared window, before any crop. */
internal data class ChatLine(val text:String, val left:Int, val top:Int, val right:Int, val bottom:Int,
    val tint: Int = 0) {
    val height get() = (bottom-top).coerceAtLeast(1)
}
internal enum class Side(val label:String) { THEM("Left · Other person"), ME("Right · You"), UNKNOWN("Unclear") }
internal data class Bubble(val side:Side,val text:String,val tags:String = "",val stamp:String? = null) {
    val key = ChatLayout.key(text)
}
internal data class ChatFrame(val number:String?, val bubbles:List<Bubble>)

internal object ChatLayout {
    private val clock = Regex("""(?i)(?:^|\s)\d{1,2}[:.]\d{2}\s*(?:a\.?m\.?|p\.?m\.?)?\s*[✓✔√vV/ ]*$""")
    private val chrome = Regex("""(?i)^(today|yesterday|online|typing[.…]*|message|type a message|unread messages?|\d+ unread messages?|forwarded|edited|block|add contact|report|delete chat|last seen .*|messages and calls are end.to.end encrypted.*|tap (here )?for more info.*)$""")
    fun key(text:String) = text.lowercase().replace(Regex("""[^\p{L}\p{M}\p{N}]"""),"")
    fun alike(a:String,b:String):Boolean {
        if (a==b) return true
        val small = if (a.length<=b.length) a else b
        val large = if (a.length<=b.length) b else a
        if (small.length<7) return false
        if (large.length-small.length>2) return false
        // OCR noise in one or two characters must not become extra evidence.
        var row = IntArray(small.length+1) { it }
        for ((i,c) in large.withIndex()) {
            val next = IntArray(row.size)
            next[0]=i+1
            for (j in small.indices) next[j+1]=minOf(row[j]+(if (c==small[j]) 0 else 1),next[j]+1,row[j+1]+1)
            if (next.min()>2) return false
            row=next
        }
        return row.last()<=2
    }

    /** Assemble split title fragments on the same row. Never guess missing digits. */
    fun headerNumber(lines:List<ChatLine>,width:Int,height:Int):String? {
        val limit=minOf(width*.24,height*.14)
        val rows=mutableListOf<MutableList<ChatLine>>()
        val digits=Regex("""(?<!\d)\+?\s*\d(?:[ ()\p{Zs}.-]*\d){9,14}(?!\d)""")
        for (line in lines.sortedBy { it.left }) {
            if ((line.top+line.bottom)/2>=limit || line.right<width*.13 || line.left>width*.91) continue
            val same=rows.firstOrNull { row ->
                val first=row.first()
                kotlin.math.abs(first.top+first.bottom-line.top-line.bottom)<maxOf(line.height,first.height)
            }
            if (same==null) rows.add(mutableListOf(line)) else same.add(line)
        }
        return rows.flatMap { row ->
            val raw=row.joinToString(" ") { it.text }.replace(Regex("""[\p{Cf}]"""),"")
                .replace(Regex("""[\p{Zs}]""")," ")
            digits.findAll(raw).mapNotNull { match ->
                NotificationEvidence.number(match.value.replace(" ",""))
            }.toList()
        }.distinct().singleOrNull()
    }

    fun parse(lines:List<ChatLine>, width:Int, height:Int):ChatFrame {
        val header = minOf(width*0.24,height*0.14)
        val number = headerNumber(lines,width,height)
        val output = mutableListOf<Bubble>()
        var prev: ChatLine? = null
        var side = Side.UNKNOWN
        var closed = false
        var stamp:String? = null
        val paragraph = StringBuilder()
        fun flush() {
            if (paragraph.isEmpty()) return
            val raw = paragraph.toString()
            val tags = if (side==Side.THEM) NotificationEvidence.timelineTags(raw) else ""
            val clean = Protection.preview(raw,side==Side.ME)
            if (clean.isNotBlank()) output.add(Bubble(side,clean,tags,stamp))
            paragraph.clear()
            stamp=null
        }
        for (line in lines.sortedWith(compareBy<ChatLine>{it.top}.thenBy{it.left})) {
            if ((line.top+line.bottom)/2 < header || line.bottom>height-width*.145 || line.height<width*.019) continue
            val original = line.text.trim()
            val time=clock.find(original)?.value?.filter(Char::isDigit)
            val text = original.replace(clock,"").trim().trimEnd('✓','✔','√').trim()
            if (text.isEmpty()) {
                if (time!=null && paragraph.isNotEmpty()) { closed=true; stamp=time }
                continue
            }
            if (chrome.matches(text) || text.none(Char::isLetterOrDigit)) continue
            if (line.top>height*.53 && (key(text) in setOf("qwertyuiop","asdfghjkl","zxcvbnm","english","englishus","englishindia") ||
                Regex("""^(?:[A-Za-z]\s+){3,}[A-Za-z]$""").matches(text))) continue
            val next = when {
                line.left<=width*.125 -> Side.THEM
                line.right>=width*.84 || line.left>=width*.55 -> Side.ME
                line.tint==1 && line.left>=width*.15 -> Side.ME
                else -> Side.UNKNOWN
            }
            val last = prev
            val wrap = last!=null && !closed && line.top-last.bottom<=maxOf(last.height,line.height)*.65 &&
                kotlin.math.abs(line.left-last.left)<width*.045 && (side==next || next==Side.UNKNOWN)
            if (!wrap) { flush(); side=next }
            if (paragraph.isNotEmpty()) paragraph.append(' ')
            paragraph.append(text)
            prev=line
            stamp=time
            closed=time!=null
        }
        flush()
        return ChatFrame(number,output.takeLast(30))
    }
}

/** Keep only new suffixes after a known overlap. Older scrollback cannot extend the cloud feed. */
internal class ChatHistory {
    private val rows = mutableListOf<Bubble>()
    val items get() = rows.toList()
    fun clear() = rows.clear()
    fun append(batch:List<Bubble>):List<Bubble> {
        val page=batch.filter { it.key.isNotEmpty() }
        if (page.isEmpty()) return emptyList()
        fun same(a:Bubble,b:Bubble) = a.side==b.side &&
            (a.stamp==null || b.stamp==null || a.stamp==b.stamp) && ChatLayout.alike(a.key,b.key)

        // Align occurrences, not unique strings. Prefer the longest contiguous match,
        // then the newest history row and earliest page end (a second "Hi" is new).
        var start=0
        if (rows.isNotEmpty()) {
            var best=0
            var end=-1
            for (i in rows.indices) for (j in page.indices) {
                if (!same(rows[i],page[j])) continue
                var n=1
                while (n<=i && n<=j && same(rows[i-n],page[j-n])) n++
                if (n==page.size) return emptyList()
                if (n>best || n==best && i>end) {
                    best=n
                    end=i
                    start=j+1
                }
            }
            if (best==0 || end<rows.size-5) return emptyList()
        }
        val added=page.drop(start)
        rows.addAll(added)
        while (rows.size>40) rows.removeAt(0)
        return added
    }
}
