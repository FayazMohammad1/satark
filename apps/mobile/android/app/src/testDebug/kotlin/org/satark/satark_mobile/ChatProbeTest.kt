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
        assertFalse(test.sampling(8999,"com.whatsapp",true))
        assertTrue(test.sampling(9000,"com.whatsapp.w4b",true))
        assertFalse(test.sampling(60000,"com.whatsapp",true))
    }
    @Test fun stopsAndExpiresWithoutLateResults() {
        val test = ChatProbe()
        test.start(0)
        assertTrue(test.changed(1))
        assertFalse(test.changed(1))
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
