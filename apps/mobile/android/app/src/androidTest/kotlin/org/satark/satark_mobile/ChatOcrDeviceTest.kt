package org.satark.satark_mobile

import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import org.junit.Assert.*
import org.junit.Test

class ChatOcrDeviceTest {
    @Test fun excludesComposerAndKeyboardBeforeRecognition() {
        val bitmap=ChatOcr.sample()
        assertFalse(ChatOcr.maskComposer(bitmap))
        val canvas=android.graphics.Canvas(bitmap)
        val paint=android.graphics.Paint().apply {
            color=android.graphics.Color.rgb(0,168,132)
            textSize=38f
        }
        canvas.drawCircle(815f,795f,53f,paint)
        paint.color=android.graphics.Color.BLACK
        canvas.drawText("Private draft",40f,805f,paint)
        canvas.drawText("Suggested words",40f,933f,paint)
        assertTrue(ChatOcr.maskComposer(bitmap))
        for (y in 742 until bitmap.height step 5) for (x in 0 until bitmap.width step 5)
            assertEquals(android.graphics.Color.BLACK,bitmap.getPixel(x,y))
        assertEquals(android.graphics.Color.WHITE,bitmap.getPixel(84,620))
        bitmap.recycle()
    }

    @Test fun hindiRecognizerCanReadGeneratedDevanagari() {
        val bitmap=android.graphics.Bitmap.createBitmap(900,1200,android.graphics.Bitmap.Config.ARGB_8888)
        val canvas=android.graphics.Canvas(bitmap)
        canvas.drawColor(android.graphics.Color.WHITE)
        val paint=android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
            color=android.graphics.Color.BLACK
            textSize=60f
        }
        canvas.drawText("नमस्ते आप कैसे हैं",50f,400f,paint)
        val latch=CountDownLatch(1)
        var hindi=false
        ChatOcr(true).use { engine ->
            engine.read(bitmap) { frame ->
                hindi=frame?.bubbles?.any { it.text.contains("आप") && it.text.contains("कैसे") } == true
                latch.countDown()
            }
            assertTrue(latch.await(30,TimeUnit.SECONDS))
            assertTrue(hindi)
        }
    }

    @Test fun readsBothSyntheticLinesWithoutProjection() {
        val latch = CountDownLatch(1)
        var frame: ChatFrame? = null
        ChatOcr().use { engine ->
            engine.read(ChatOcr.sample()) { lines ->
                frame = lines
                latch.countDown()
            }
            assertTrue(latch.await(30,TimeUnit.SECONDS))
            val result=requireNotNull(frame)
            val observed=result.bubbles.joinToString(" ") { it.text }.lowercase()
            assertEquals("+919000000000",result.number)
            assertEquals(listOf(Side.THEM,Side.ME,Side.THEM),result.bubbles.map { it.side })
            assertTrue(observed.contains("tomorrow") && observed.contains("lunch"))
            // Exercise real Android recognition through the same two-message gate as the live session.
            val now=java.time.Instant.now()
            val peer=java.util.UUID.randomUUID()
            CloudReview.clear()
            CloudReview.context(java.util.UUID.randomUUID(),peer,now,"notification_event","messaging",
                "Can we meet tomorrow?",false,"wa")
            val known=CloudReview.whatsappMessages(peer,now)
            val feed=ChatFeed()
            val fresh=feed.observe(result.bubbles,known,3100)
            assertEquals(listOf(Side.ME,Side.THEM),fresh.map { it.side })
            val payloads=fresh.mapIndexed { index,bubble ->
                CloudReview.context(java.util.UUID.randomUUID(),peer,now.plusMillis(index+1L),
                    "notification_event","messaging",bubble.text,bubble.side==Side.ME,"wa,screen")
            }
            assertTrue(payloads.first()==null)
            val review=requireNotNull(payloads.last())
            assertTrue(review.contains("lunch") && review.contains("cafe") && !review.contains("90000"))
            assertTrue(feed.observe(result.bubbles,known,16000).isEmpty())
            CloudReview.clear()
        }
    }
}
