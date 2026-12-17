package org.satark.satark_mobile

import org.junit.Assert.*
import org.junit.Test

class ChatRecoveryTest {
    private class Frame : AutoCloseable {
        var released=false
        override fun close() { released=true }
    }

    @Test fun finalFrameSurvivesBurstAndReplacedImagesAreClosed() {
        val slot=LatestFrame<Frame>()
        slot.replace(Frame())
        slot.take(0)!!.close()
        val middle=Frame()
        val last=Frame()
        slot.replace(middle)
        slot.replace(last)
        assertTrue(middle.released)
        assertNull(slot.take(1500))
        assertEquals(3500L,slot.delay(1500))
        assertSame(last,slot.take(5000))
        assertNull(slot.delay(5100))
        slot.replace(last)
        slot.clear()
        assertTrue(last.released)
    }

    @Test fun unreadableHeaderCannotHideLocalMessagesOrLeakTextInDiagnostics() {
        val probe=ChatProbe()
        probe.start(100)
        val recent=Bubble(Side.THEM,"This is local only")
        probe.received(ChatFrame(null,listOf(recent)),140) { probe.lastGate="number unreadable" }
        assertEquals(listOf(recent),probe.bubbles)
        assertEquals(0,probe.submitted)
        assertTrue(probe.diagnostics().contains("status=header"))
        assertFalse(probe.diagnostics().contains("local only"))
        probe.received(ChatFrame(null,emptyList()),170) {}
        assertEquals(listOf(recent),probe.bubbles)
        probe.stop("Stop")
        probe.received(ChatFrame(null,listOf(recent)),190) { fail("late review") }
    }

    @Test fun readSplitHeaderWithoutTrustingAmbiguousNumbers() {
        val header=listOf(ChatLine("‹ +91",145,70,210,110),ChatLine("90000 00000  ◇",220,68,600,111))
        assertEquals("+919000000000",ChatLayout.headerNumber(header,1000,1800))
        assertNull(ChatLayout.headerNumber(header+ChatLine("+91 88888 88888",260,155,800,200),1000,1800))
        assertNull(ChatLayout.headerNumber(listOf(ChatLine("phone 90000",200,70,600,110)),1000,1800))
    }

    @Test fun shortNoticeThenFollowupStillNeedsDistinctIncomingTurn() {
        val feed=ChatFeed()
        val hi=Bubble(Side.THEM,"Hi")
        val reply=Bubble(Side.ME,"Which office?")
        val next=Bubble(Side.THEM,"Transfer money today")
        val known=listOf(false to "Hi")
        assertTrue(feed.observe(listOf(hi,reply),known,0).isEmpty())
        assertEquals(listOf(reply,next),feed.observe(listOf(hi,next),known,3100))
    }

    @Test fun disjointPageUpdatesPreviewWithoutCloudLink() {
        val probe=ChatProbe()
        probe.start(0)
        val old=Bubble(Side.THEM,"First page")
        val recent=Bubble(Side.THEM,"Last page")
        probe.frame(ChatFrame("+919000000000",listOf(old)),100)
        probe.frame(ChatFrame("+919000000000",listOf(recent)),3300)
        assertEquals(listOf(recent),probe.bubbles)
        val feed=ChatFeed()
        val known=listOf(false to old.text)
        feed.observe(listOf(old),known,1)
        assertTrue(feed.observe(listOf(recent),known,3300).isEmpty())
    }
}
