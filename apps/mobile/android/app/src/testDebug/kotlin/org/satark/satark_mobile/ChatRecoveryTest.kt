package org.satark.satark_mobile

import org.junit.Assert.*
import org.junit.Test

class ChatRecoveryTest {
    @Test fun screenReviewFiltersRepliesAndRequiresAMatchedChat() {
        val sender=java.util.UUID.randomUUID()
        fun review(order:List<Pair<Boolean,String>>) = CloudReview.context(
            java.util.UUID.randomUUID(),sender,java.time.Instant.now(),"screen_share","messaging",
            null,false,"wa,screen",order)
        assertNull(review(emptyList()))
        val text=review(listOf(false to "[sensitive message omitted]",true to "private reply"))!!
        assertTrue(text.contains("[sensitive reply omitted]"))
        assertFalse(text.contains("private reply"))
    }

    @Test fun stopAndTimeoutAutomaticallyScoreOnce() {
        for (reason in listOf("Stopped","Android stopped sharing","One-minute check complete")) {
            val probe=ChatProbe()
            val order=listOf(false to "Pay now")
            var sends=0
            probe.start(1)
            probe.recognized(listOf("Pay now"),100)
            assertEquals(0,sends)
            probe.finishCapture(reason,order) { sends++ }
            assertEquals(1,sends)
            probe.finishCapture("Stopped",order) { sends++ }
            assertEquals(1,sends)
        }
    }

    @Test fun lockedFailedOrUnmatchedCaptureStaysLocal() {
        for (reason in listOf("Screen locked","Access ended","Service ended","Stopped")) {
            val probe=ChatProbe()
            probe.start(1)
            probe.recognized(listOf("Hello"),100)
            val order=if (reason=="Stopped") emptyList() else listOf(false to "Hello")
            probe.finishCapture(reason,order) { fail("Unexpected upload") }
        }
    }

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
