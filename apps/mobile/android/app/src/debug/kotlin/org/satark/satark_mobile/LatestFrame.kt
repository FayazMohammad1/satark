package org.satark.satark_mobile

/** A coalescing slot owns at most one pending image. A quiet display still gets its last scan. */
internal class LatestFrame<T: AutoCloseable> {
    private var pending:T?=null
    private var due=0L
    fun replace(image:T) {
        pending?.close()
        pending=image
    }
    fun delay(now:Long):Long? = if (pending==null) null else (due-now).coerceAtLeast(0)
    fun take(now:Long):T? {
        if (delay(now)!=0L) return null
        val item=pending
        pending=null
        due=now+ChatProbe.SAMPLE
        return item
    }
    fun clear() {
        pending?.close()
        pending=null
        due=0
    }
}
