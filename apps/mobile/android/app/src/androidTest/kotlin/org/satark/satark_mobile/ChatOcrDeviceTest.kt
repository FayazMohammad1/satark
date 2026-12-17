package org.satark.satark_mobile

import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import org.junit.Assert.*
import org.junit.Test

class ChatOcrDeviceTest {
    @Test fun launcherAndNotificationsUseTheCheckShield() {
        val context=androidx.test.platform.app.InstrumentationRegistry.getInstrumentation().targetContext
        val icon=context.packageManager.getApplicationIcon(context.applicationInfo)
        if (android.os.Build.VERSION.SDK_INT>=26) {
            assertTrue(icon is android.graphics.drawable.AdaptiveIconDrawable)
            if (android.os.Build.VERSION.SDK_INT>=33)
                assertNotNull((icon as android.graphics.drawable.AdaptiveIconDrawable).monochrome)
        }
        val mark=requireNotNull(context.getDrawable(R.drawable.ic_satark))
        val bitmap=android.graphics.Bitmap.createBitmap(88,88,android.graphics.Bitmap.Config.ARGB_8888)
        mark.setBounds(0,0,88,88)
        mark.draw(android.graphics.Canvas(bitmap))
        // A tinted notification needs transparent pixels for both the check and exterior.
        assertEquals(0,android.graphics.Color.alpha(bitmap.getPixel(1,1)))
        assertEquals(255,android.graphics.Color.alpha(bitmap.getPixel(44,24)))
        assertEquals(0,android.graphics.Color.alpha(bitmap.getPixel(44,41)))
        bitmap.recycle()
        assertEquals(R.drawable.ic_satark,SignalDelivery.ongoing(context).smallIcon.resId)
    }

    @Test fun closingShortcutDialogLeavesServiceOwnedSessionIntact() {
        if (android.os.Build.VERSION.SDK_INT<34) return
        val driver=androidx.test.platform.app.InstrumentationRegistry.getInstrumentation()
        val probe=ChatProbeService.probe
        // No capture token or screen permission. Simulate the foreground service's state.
        val activity=driver.startActivitySync(android.content.Intent(driver.targetContext,ChatProbeActivity::class.java)
            .putExtra("shortcut",true).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK))
        try {
            val destroyed=CountDownLatch(1)
            val callback=object:android.app.Application.ActivityLifecycleCallbacks {
                override fun onActivityDestroyed(a:android.app.Activity) { if (a===activity) destroyed.countDown() }
                override fun onActivityCreated(a:android.app.Activity,b:android.os.Bundle?) {}
                override fun onActivityResumed(a:android.app.Activity) {}
                override fun onActivityStarted(a:android.app.Activity) {}
                override fun onActivityStopped(a:android.app.Activity) {}
                override fun onActivityPaused(a:android.app.Activity) {}
                override fun onActivitySaveInstanceState(a:android.app.Activity,b:android.os.Bundle) {}
            }
            activity.registerActivityLifecycleCallbacks(callback)
            driver.runOnMainSync {
                probe.start(android.os.SystemClock.elapsedRealtime())
                activity.finish()
            }
            assertTrue(destroyed.await(8,TimeUnit.SECONDS))
            assertTrue(probe.active)
        } finally {
            driver.runOnMainSync { probe.clear(); if (!activity.isFinishing) activity.finish() }
        }
    }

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

    @Test fun snapshotIgnoresDraftAndKeyboardChangesButDetectsAShortReply() {
        fun hash(draft:String,reply:Boolean):Int {
            val bitmap=ChatOcr.sample()
            val canvas=android.graphics.Canvas(bitmap)
            val paint=android.graphics.Paint().apply { textSize=32f }
            canvas.drawText(draft,60f,829f,paint)
            canvas.drawText(draft,70f,960f,paint)
            if (reply) canvas.drawText("OK",690f,714f,paint)
            paint.color=android.graphics.Color.rgb(0,168,132)
            canvas.drawCircle(815f,824f,53f,paint)
            assertTrue(ChatOcr.maskComposer(bitmap))
            return ChatOcr.fingerprint(bitmap).also { bitmap.recycle() }
        }
        val original=hash("draft",false)
        assertEquals(original,hash("other",false))
        assertNotEquals(original,hash("other",true))
    }

    @Test fun bubbleEdgesSeparateRepeatsAndIdentifyIndentedTextInLightAndDarkThemes() {
        for (dark in listOf(false,true)) {
            val bitmap=android.graphics.Bitmap.createBitmap(1000,1800,android.graphics.Bitmap.Config.ARGB_8888)
            val canvas=android.graphics.Canvas(bitmap)
            canvas.drawColor(if (dark) 0xff101010.toInt() else 0xffe6ddd6.toInt())
            val paint=android.graphics.Paint()
            paint.color=if (dark) 0xff202c33.toInt() else android.graphics.Color.WHITE
            canvas.drawRect(30f,290f,700f,350f,paint)
            canvas.drawRect(30f,355f,700f,420f,paint)
            paint.color=if (dark) 0xff234459.toInt() else 0xffbfd6ff.toInt()
            canvas.drawRect(180f,500f,975f,640f,paint)
            val lines=listOf(
                ChatLine("Pay now",170,300,470,345),
                ChatLine("Pay now",170,365,470,410),
                ChatLine("Which",210,512,410,555),
                ChatLine("office?",212,573,430,614))
            val page=ChatLayout.parse(ChatOcr.withBubbleEdges(bitmap,lines),1000,1800)
            assertEquals(listOf(Side.THEM,Side.THEM,Side.ME),page.bubbles.map { it.side })
            assertEquals(listOf("Pay now","Pay now","Which office?"),page.bubbles.map { it.text })
            bitmap.recycle()
        }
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
