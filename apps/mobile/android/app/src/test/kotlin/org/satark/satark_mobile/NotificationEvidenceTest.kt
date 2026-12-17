package org.satark.satark_mobile

import org.junit.Assert.*
import org.junit.Test

class NotificationEvidenceTest {
    @Test fun reuseOnlyTheRememberedReadableFolder() {
        assertFalse(hasRecordingFolder(null,listOf("other")))
        assertTrue(hasRecordingFolder("calls",listOf("other","calls")))
        assertFalse(hasRecordingFolder("calls",listOf("other")))
        assertFalse(hasRecordingFolder("calls",emptyList()))
    }

    @Test fun dismissOnlyInsideVisibleCircle() {
        assertTrue(overDismissTarget(150f,650f,100,600,100))
        assertFalse(overDismissTarget(101f,601f,100,600,100))
        assertFalse(overDismissTarget(100f,600f,100,600,0))
    }

    @Test fun includeHiddenFoldersAndAudioOnly() {
        assertTrue(FolderItem.visible(".calls","vnd.android.document/directory"))
        assertTrue(FolderItem.visible(".voice.M4A","application/octet-stream"))
        assertTrue(FolderItem.visible("call","audio/amr"))
        assertFalse(FolderItem.visible(".nomedia","application/octet-stream"))
        assertFalse(FolderItem.visible("private.txt","text/plain"))
    }

    @Test fun shieldExpiresAfterTwoMinutesOrWhenMonitoringChanges() {
        val offer = ShieldOffer(java.util.UUID.randomUUID(),"run",100L)
        assertTrue(offer.valid(120099L,"run"))
        assertFalse(offer.valid(120100L,"run"))
        assertFalse(offer.valid(101L,"other"))
    }

    @Test fun measuresPcmDurationAndDistinguishesMissingFromMixedMuteSignals() {
        val stats = CaptureStats()
        stats.observe(ByteArray(16000), 16000, null)
        assertEquals("Android mute status unavailable", stats.snapshot()["muteStatus"])
        stats.observe(ByteArray(16000), 16000, true)
        assertEquals(1000, stats.snapshot()["durationMs"])
        assertEquals(500, stats.snapshot()["unknownMs"])
        assertEquals(500, stats.snapshot()["mutedMs"])
        stats.observe(ByteArray(32000), 32000, false)
        assertEquals(2000, stats.snapshot()["durationMs"])
        assertEquals("Android muted part of the clip", stats.snapshot()["muteStatus"])
    }

    @Test fun blocksMostlyMutedClipWithBriefSoundAtHangUp() {
        val stats = CaptureStats()
        val silence = ByteArray(32000)
        repeat(45) { stats.observe(silence, silence.size, true) }
        assertTrue(stats.sustainedMute)
        val tail = ByteArray(3200) { 1 }
        stats.observe(tail, tail.size, false)
        assertFalse(stats.sustainedMute)
        assertEquals(45100, stats.snapshot()["durationMs"])
        assertEquals(45000, stats.snapshot()["mutedMs"])
        assertEquals(100, stats.snapshot()["soundMs"])
        assertTrue(stats.mostlyMutedWithLittleSound)
        assertTrue(CallCheckResult.noAudio(stats.sawMute).contains("No upload"))
        assertTrue(CallCheckResult.failure(422, stats.sawMute).contains("muted"))
    }

    @Test fun keepsRecoveredSoundAndUnknownMuteStatusEligible() {
        val stats = CaptureStats()
        val quiet = ByteArray(32000) { if (it % 2 == 0) 2 else 0 }
        repeat(10) { stats.observe(quiet, quiet.size, null) }
        assertEquals(0, stats.snapshot()["soundMs"])
        assertFalse(stats.mostlyMutedWithLittleSound)
        val mixed = CaptureStats()
        repeat(10) { mixed.observe(quiet, quiet.size, true) }
        val signal = ByteArray(32000) { if (it % 2 == 0) -100 else -1 }
        mixed.observe(signal, signal.size, false)
        assertEquals(1000, mixed.snapshot()["soundMs"])
        assertFalse(mixed.mostlyMutedWithLittleSound)
    }

    @Test fun distinguishesMissingAudioFromServiceFailures() {
        for (pcm in listOf(ByteArray(32000), ByteArray(50) { 1 })) {
            assertTrue(runCatching { ReviewRecorder.validateAudio(pcm) }.exceptionOrNull() is NoCallAudio)
        }
        ReviewRecorder.validateAudio(ByteArray(32000) { 1 })
        assertTrue(CallCheckResult.failure(409).contains("event missing"))
        assertTrue(CallCheckResult.failure(424).contains("Sarvam"))
        assertTrue(CallCheckResult.failure(422).contains("speech"))
        assertTrue(CallCheckResult.failure(502).contains("Transcription"))
    }

    @Test fun classifiesVisiblePressureWithoutScoringAnOrdinaryConversation() {
        assertEquals(emptyList<String>(), NotificationEvidence.cues("Thanks for calling. See you soon."))
        assertEquals(listOf("isolation", "payment_ask"), NotificationEvidence.cues("Keep this secret. Send money now."))
    }

    @Test fun distinguishesReplyIntentFromRefusal() {
        assertEquals("reply_intent", NotificationEvidence.replyCue("I will pay"))
        assertEquals("reply_declined", NotificationEvidence.replyCue("I will not pay"))
        assertEquals("reply", NotificationEvidence.replyCue("Who is this?"))
    }

    @Test fun timelineUsesLabelsWithoutSharingLinks() {
        assertEquals("cyber,skype,video,link",NotificationEvidence.timelineTags(
            "I am from cyber cell. Join Skype video call https://example.test/private"))
    }

    @Test fun extractsOnlyAnExplicitPhoneNumber() {
        assertEquals("+919999999999", NotificationEvidence.number("tel:+91 99999-99999"))
        assertNull(NotificationEvidence.number("Family group"))
        assertNull(NotificationEvidence.number("2 new messages"))
        assertNull(NotificationEvidence.number("XX-1234"))
    }

    @Test fun cloudContextRedactsAndSeparatesSenders() {
        CloudReview.clear()
        val time = java.time.Instant.now()
        val first = java.util.UUID.randomUUID()
        val second = java.util.UUID.randomUUID()
        fun message(peer: java.util.UUID, text: String, seconds: Long) =
            CloudReview.context(java.util.UUID.randomUUID(), peer, time.plusSeconds(seconds), "notification_event","messaging",text,false)
        assertNull(message(first,"OTP 123456",0))
        assertFalse(message(first,"unfamiliar scheme",1)!!.contains("123456"))
        assertNull(message(second,"hello",2))
        assertFalse(message(second,"lunch",3)!!.contains("unfamiliar scheme"))
        val call = CloudReview.context(java.util.UUID.randomUUID(),first,time.plusSeconds(4),"unknown_call","unknown",null,false)!!
        assertTrue(call.contains("unfamiliar scheme"))
        assertFalse(call.contains("lunch"))
        val active = CloudReview.context(java.util.UUID.randomUUID(),first,time.plusSeconds(601),"call_state","unknown",null,false,"cell_600")!!
        assertTrue(active.contains("600 seconds"))
        assertTrue(CloudReview.context(java.util.UUID.randomUUID(),null,time.plusSeconds(602),
            "app_foreground","payment",null,false)!!.contains("unfamiliar scheme"))
        assertNull(CloudReview.context(java.util.UUID.randomUUID(),null,time.plusSeconds(902),
            "app_foreground","payment",null,false))
    }

    @Test fun noSpeechOrMessagesMeansNoCloudAssessmentForCallThenPayment() {
        CloudReview.clear()
        val now=java.time.Instant.now()
        assertNull(CloudReview.context(java.util.UUID.randomUUID(),java.util.UUID.randomUUID(),now,"unknown_call","unknown",null,false))
        assertNull(CloudReview.context(java.util.UUID.randomUUID(),null,now.plusSeconds(1),"app_foreground","payment",null,false))
    }

    @Test fun segmentKeepsFinalFramesAndProducesBoundedMonoWav() {
        val audio=RecordingSegments(1)
        val input=java.nio.ByteBuffer.allocate(48000*4+12)
        audio.add(input,48000,2)
        assertTrue(audio.full)
        assertEquals(12,input.remaining())
        val wav=audio.wav()
        assertEquals(32044,wav.size)
        assertEquals("RIFF",String(wav,0,4))
        audio.add(input,48000,2)
        assertEquals(46,audio.wav().size)
    }
}
