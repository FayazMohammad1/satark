package org.satark.satark_mobile

import java.time.Instant
import java.util.UUID
import org.junit.Assert.*
import org.junit.Test

class ProtectionTest {
    @Test fun matchOnlyExplicitRequestsAndEscalateSensitiveSmsForReview() {
        val labels=mapOf("tg" to "Telegram", "pay" to "PhonePe", "x" to "Skype")
        assertEquals("Telegram",AppRequests.target("opne telegram I will send you",labels))
        assertEquals("Skype",AppRequests.target("switch to Skype",labels))
        assertEquals("PhonePe",AppRequests.target("Open phone pe",labels))
        assertNull(AppRequests.target("do not open Telegram",labels))
        assertNull(AppRequests.target("Telegram was down",labels))
        CloudReview.clear()
        val peer=UUID.randomUUID()
        fun sms(tag:String)=CloudReview.context(UUID.randomUUID(),peer,Instant.now(),
            "notification_event","messaging","send your PIN",false,tag)
        assertNull(sms("sms"))
        CloudReview.clear()
        assertTrue(sms("sms,secret")!!.contains("sensitive credentials requested"))
        CloudReview.clear()
    }

    @Test fun resumeOnlyAnOptedInPairedMonitorWithAccessAfterUpgrade() {
        assertTrue(shouldResumeMonitoring(true,false,true,true,true))
        assertFalse(shouldResumeMonitoring(false,false,true,true,true))
        assertFalse(shouldResumeMonitoring(true,true,true,true,true))
        assertFalse(shouldResumeMonitoring(true,false,false,true,true))
        assertFalse(shouldResumeMonitoring(true,false,true,false,true))
        assertFalse(shouldResumeMonitoring(true,false,true,true,false))
    }

    @Test fun linkIndicatorsAndSafeText() {
        fun reason(text: String) = Protection.caution(Protection.tags(text))
        assertEquals("link",reason("https://bit.ly/example"))
        assertEquals("link",reason("https://sbi.co.in.kyc.example/check"))
        assertEquals("link",reason("https://uidai-update.example/path"))
        assertEquals("link",reason("https://files.example/app.APK?secret=abc"))
        assertNull(reason("Visit https://www.sbi.co.in/"))
        assertNull(reason("Lunch tomorrow?"))
        assertTrue("suspect" in Protection.tags("https://reported.example",setOf("reported.example")))
        assertFalse(Protection.preview("abcDEF is my password",false).contains("abcDEF"))
        assertFalse(Protection.preview("ABCDE1234Z",false).contains("ABCDE"))
        assertFalse(Protection.preview("bit.ly/secret?id=10",false).contains("secret"))
    }

    @Test fun sensitiveRequestsAndAdvice() {
        assertNull(Protection.caution(Protection.tags("Never share your OTP")))
        assertTrue(Protection.verificationNotice("Your OTP is 123456. Do not share it"))
        assertFalse(Protection.verificationNotice("Please send OTP 123456"))
        for (field in listOf("OTP","UPI PIN","AADHAAR","password","CVV","card details","PAN card")) {
            assertEquals("secret",Protection.caution(Protection.tags("please send your $field")))
        }
        assertEquals("access",Protection.caution(Protection.tags("Install AnyDesk now")))
        assertEquals("access",Protection.caution(Protection.tags("Please share your screen")))
        assertTrue(Protection.remoteApp("com.anydesk.anydeskandroid"))
        assertFalse(Protection.remoteApp("org.example.anydesk"))
    }

    @Test fun sensitiveSmsCanStartReviewButUnrelatedSignalsStillRequireMatchingPeer() {
        CloudReview.clear()
        val a = UUID.randomUUID()
        val b = UUID.randomUUID()
        val now = Instant.now()
        fun turn(t: Long, sender: UUID?, body: String, detail: String, kind: String="notification_event",reply: Boolean=false) =
            CloudReview.context(UUID.randomUUID(),sender,now.plusSeconds(t),kind,"other",body,reply,detail)
        assertTrue(turn(0,a,"Send your password","sms,secret")!!.contains("[sensitive message omitted]"))
        assertNull(turn(1,null,"","", "verification_event"))
        assertNull(turn(2,a,"NeverUploadThis","wa",reply=true))
        val text=turn(3,a,"install AnyDesk","tg,access")!!
        assertTrue(text.contains("SMS") && text.contains("Telegram") && text.contains("Verification notification"))
        assertFalse(text.contains("NeverUploadThis"))
        assertTrue(turn(4,null,"","remote","app_foreground")!!.contains("Screen sharing unconfirmed"))
        assertNull(CloudReview.related(now.plusSeconds(305),"access"))
        val call = UUID.randomUUID()
        CloudReview.context(call,a,now.plusSeconds(5),"unknown_call","unknown",null,false)
        assertEquals(a,CloudReview.peerFor(call))
        assertNull(CloudReview.peerFor(UUID.randomUUID()))
        turn(6,b,"hello","wa")
        assertNull(CloudReview.related(now.plusSeconds(6),"secret"))
        assertNull(CloudReview.related(now.plusSeconds(6),"access"))
        assertEquals(Protection.canonical("9123456789"),Protection.canonical("+919123456789"))
        assertEquals("+449123456789",Protection.canonical("+449123456789"))
    }

    @Test fun translatedAdviceAndCautionReplay() {
        val history = CautionHistory()
        val id = UUID.randomUUID()
        assertTrue(history.allow(id,"secret",1))
        assertFalse(history.allow(id,"secret",50000))
        assertFalse(history.allow(UUID.randomUUID(),"secret",500))
        assertTrue(history.allow(UUID.randomUUID(),"access",500))
        for (lang in Advice.languages) {
            assertEquals(5,Advice.forCode(lang).choices.size)
            assertNotEquals(Advice.forCode(lang).risk,Advice.forCode(lang).payment)
        }
        assertEquals(5,Advice.languages.map { Advice.forCode(it).payment }.distinct().size)
    }
}
