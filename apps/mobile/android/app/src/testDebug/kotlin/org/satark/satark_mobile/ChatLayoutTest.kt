package org.satark.satark_mobile

import org.junit.Assert.*
import org.junit.Test
import java.time.Instant
import java.util.UUID

class ChatLayoutTest {
    private val hello=Bubble(Side.THEM,"Hello from the cyber cell")
    private val reply=Bubble(Side.ME,"Which office?")
    private val request=Bubble(Side.THEM,"Transfer money immediately")

    @Test fun keepsHeaderOutOfChatJoinsWrapsAndDropsTimestamps() {
        val frame=ChatLayout.parse(listOf(
            ChatLine("+91 90000 00000",180,90,620,130),
            ChatLine("Today",438,310,560,355),
            ChatLine("Please send",52,520,388,565),
            ChatLine("the form 10:25 AM",53,575,600,620),
            ChatLine("10:26 AM",775,804,908,840),
            ChatLine("I will check",585,746,840,792,1),
            ChatLine("uncertain",356,970,603,1020),
            ChatLine("Message",275,1890,450,1940)
        ),1000,2000)
        assertEquals("+919000000000",frame.number)
        assertEquals(listOf("Please send the form","I will check","uncertain"),frame.bubbles.map { it.text })
        assertEquals(listOf(Side.THEM,Side.ME,Side.UNKNOWN),frame.bubbles.map { it.side })
    }

    @Test fun scrollbackAndOcrDriftCannotCreateExtraTurns() {
        val history=ChatHistory()
        history.append(listOf(hello,reply))
        assertTrue(history.append(listOf(hello)).isEmpty())
        assertEquals(listOf(request),history.append(listOf(reply,request)))
        assertTrue(history.append(listOf(request.copy(text="Transfer money immediatelv"))).isEmpty())
        assertTrue(history.append(listOf(hello,reply,request)).isEmpty())
        assertEquals(3,history.items.size)
    }

    @Test fun cloudRequiresAnchorAndAdditionalIncomingMessage() {
        val feed=ChatFeed()
        val known=listOf(false to hello.text)
        assertTrue(feed.observe(listOf(request),known,0).isEmpty())
        assertFalse(feed.matched)
        assertTrue(feed.observe(listOf(hello,reply),known,1).isEmpty())
        val unclear=Bubble(Side.UNKNOWN,"unknown")
        assertEquals(listOf(reply,request),feed.observe(listOf(hello,reply,unclear,request),known,5))
        assertTrue(feed.observe(listOf(request),known,13000).isEmpty())
    }

    @Test fun batchAndIgnoreASecondCopyFromNotification() {
        val feed=ChatFeed()
        val known=listOf(false to hello.text)
        assertEquals(listOf(request),feed.observe(listOf(hello,request),known,1))
        assertTrue(feed.observe(listOf(request,reply),known,12000).isEmpty())
        val message=Bubble(Side.THEM,"Please call back")
        assertEquals(listOf(reply),feed.observe(listOf(request,reply,message),known+(false to message.text),12001))
    }

    @Test fun samePeerContextCarriesScreenUncertaintyAndFiltersSecrets() {
        CloudReview.clear()
        val at=Instant.now()
        val peer=UUID.randomUUID()
        val first=CloudReview.context(UUID.randomUUID(),peer,at,"notification_event","messaging",hello.text,false,"wa")
        assertNull(first)
        assertEquals(listOf(false to hello.text),CloudReview.whatsappMessages(peer,at))
        assertTrue(CloudReview.whatsappMessages(UUID.randomUUID(),at).isEmpty())
        val next=CloudReview.context(UUID.randomUUID(),peer,at.plusSeconds(2),"notification_event","messaging","Please send OTP 431234",false,"wa,screen,secret")!!
        assertTrue(next.contains("direction estimated"))
        assertFalse(next.contains("431234"))
        CloudReview.clear()
    }
}
