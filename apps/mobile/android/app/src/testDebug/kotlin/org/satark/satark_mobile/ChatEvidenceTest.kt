package org.satark.satark_mobile

import org.junit.Assert.*
import org.junit.Test
import java.time.Instant
import java.util.UUID

class ChatEvidenceTest {
    @Test fun earlierThreatsAndRealRepeatsReachTheModelInScreenOrder() {
        val greeting="Hi, I am from the local police station."
        val parcel="Your Aadhaar is linked to an illegal parcel."
        val threat="Transfer money immediately or you will be arrested. Tell no one."
        val lines=listOf(greeting,"So?",parcel,threat,"Okay","Phonepe?","Yes send 50000 fast",
            "Hello from the cyber cell.","Which office",parcel,threat,greeting)
        val page=ChatLayout.parse(lines.mapIndexed { i,text ->
            val top=300+i*100
            if (i in setOf(1,4,5,8)) ChatLine(text,580,top,725,top+42)
            else ChatLine(text,55,top,915,top+42)
        },1000,2000).bubbles
        assertEquals(8,page.count { it.side==Side.THEM })
        assertEquals(4,page.count { it.side==Side.ME })
        val peer=UUID.randomUUID()
        val now=Instant.now()
        CloudReview.clear()
        CloudReview.context(UUID.randomUUID(),peer,now,"notification_event","messaging",greeting,false,"wa")
        val feed=ChatFeed()
        val known=CloudReview.whatsappMessages(peer,now)
        val batch=feed.observe(page,known,0)
        assertEquals(11,batch.size)
        val review=batch.mapIndexed { i,b ->
            CloudReview.context(UUID.randomUUID(),peer,now.plusMillis(i+1L),"notification_event","messaging",
                b.text,b.side==Side.ME,"wa,screen",feed.order)
        }.last()!!
        assertEquals(2,review.lines().count { it.contains("illegal parcel") })
        assertEquals(2,review.lines().count { it.contains("arrested") })
        assertTrue(review.contains("send [number] fast"))
        assertFalse(review.contains("50000"))
        assertTrue(review.lines().last().endsWith(greeting))
        assertTrue(feed.observe(page,known,14000).isEmpty())
        CloudReview.clear()
    }

    @Test fun adjacentRepeatedMessagesSurviveRepainting() {
        val history=ChatHistory()
        val a=Bubble(Side.THEM,"Please reply")
        history.append(listOf(a))
        assertEquals(listOf(a),history.append(listOf(a,a)))
        assertTrue(history.append(listOf(a,a)).isEmpty())
        assertEquals(2,history.items.size)
    }

    @Test fun keepCredentialValuesAndRequestsPrivate() {
        assertEquals("[sensitive message omitted]",Protection.preview("Aadhaar 1234 5678 9999",false))
        assertEquals("[sensitive message omitted]",Protection.preview("Send Aadhaar",false))
        assertEquals("[sensitive reply omitted]",Protection.preview("My Aadhaar",true))
    }
}
