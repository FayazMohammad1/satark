package org.satark.satark_mobile

import org.junit.Assert.*
import org.junit.Test

class ChatProbeTest {
    @Test fun requiresVisibleWhatsAppAndActiveTimeWindow() {
        val test = ChatProbe()
        assertFalse(test.sampling(0,"com.whatsapp",true))
        test.start(0)
        assertFalse(test.sampling(0,"com.phonepe.app",true))
        assertFalse(test.sampling(3000,"com.whatsapp",false))
        assertTrue(test.sampling(6000,"com.whatsapp",true))
        assertFalse(test.sampling(10999,"com.whatsapp",true))
        assertTrue(test.sampling(11000,"com.whatsapp.w4b",true))
        assertFalse(test.sampling(60000,"com.whatsapp",true))
    }
    @Test fun returningToChatKeepsServiceSessionAndItsDeadline() {
        val probe=ChatProbe()
        probe.start(100)
        probe.recognized(listOf("Synthetic message"),200)
        probe.leaveScreen(false)
        assertTrue(probe.active)
        assertEquals("Synthetic message",probe.latest)
        assertTrue(probe.sampling(5100,"com.whatsapp",true))
        assertFalse(probe.sampling(60100,"com.whatsapp",true))
        probe.stop("Stopped")
        assertFalse(probe.active)
        probe.start(62000)
        probe.leaveScreen(true)
        assertFalse(probe.active)
    }

    @Test fun stopsAndExpiresWithoutLateResults() {
        val test = ChatProbe()
        test.start(0)
        assertTrue(test.changed(1))
        assertFalse(test.changed(1))
        assertEquals(1,test.unchanged)
        assertTrue(test.changed(2))
        test.recognized(listOf("Hello"),500)
        test.stop("Stopped")
        test.recognized(listOf("Late"),700)
        assertEquals("Hello",test.latest)
        test.expire(120500)
        assertTrue(test.latest.isEmpty())
    }
    @Test fun masksSensitiveLinesAndBoundsPreview() {
        val text = ChatProbe.preview(listOf("Hi","OTP 123456","visit https://example.org/foo","1234"))
        assertTrue(text.contains("Hi"))
        assertFalse(text.contains("1234") || text.contains("example.org"))
        assertTrue(ChatProbe.preview(List(90) { "x".repeat(900) }).length<=1200)
    }
}
