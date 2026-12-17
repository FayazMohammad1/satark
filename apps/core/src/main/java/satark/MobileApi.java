package satark;

import satark.client.InternalApi;
import tools.jackson.databind.JsonNode;
import jakarta.servlet.http.HttpServletRequest;
import java.nio.charset.StandardCharsets;
import java.security.*;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.*;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

@RestController
class MobileApi {
    record PairingInput(String label) {}
    record DevicePairing(UUID id, String label, String token) {}
    record DeviceSignal(UUID signalId, String kind, String source, Instant observedAt,
                        int riskScore, String appCategory, UUID senderRef, List<String> cues, String reviewText, Boolean reply, String detail, UUID contextSender) {}
    private static final Set<String> KINDS = Set.of("unknown_call", "call_state", "notification_call", "notification_event",
        "app_foreground", "screen_share", "verification_event");
    private static final Set<String> SOURCES = Set.of("call_screening", "notification_listener", "usage_access", "manual");
    private static final Set<String> CATEGORIES = Set.of("unknown", "messaging", "payment", "other");
    private final JdbcTemplate db;
    private final Sessions sessions;
    private final InternalApi ai;
    private final org.springframework.transaction.support.TransactionTemplate transactions;
    MobileApi(JdbcTemplate db, Sessions sessions, InternalApi ai,
              org.springframework.transaction.support.TransactionTemplate transactions) {
        this.transactions=transactions;
        this.db=db;
        this.sessions=sessions;
        this.ai=ai;
    }

    record TextInput(String text) {}
    record AudioInput(String audio, Boolean englishSpeakers) {}

    @PostMapping("/api/mobile/assess")
    JsonNode assess(HttpServletRequest req, @RequestBody TextInput input) {
        sessions.require(req,"citizen");
        return runReview(input.text(), false);
    }

    record TranscriptionInput(String audio, Boolean englishSpeakers, UUID callId) {}

    @PostMapping("/api/mobile/transcribe")
    JsonNode transcribe(HttpServletRequest req, @RequestBody TranscriptionInput input) {
        if(req.getHeader("Authorization")==null) sessions.require(req,"citizen");
        else {
            requireShieldCall(req,input.callId());
            if(!Boolean.TRUE.equals(input.englishSpeakers())) throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        }
        return runReview(input.audio(), true, input.englishSpeakers());
    }

    private JsonNode runReview(String value, boolean audio) {
        return runReview(value,audio,false);
    }

    private JsonNode runReview(String value, boolean audio, Boolean englishSpeakers) {
        if (value == null || value.isBlank() || value.length() > (audio ? 7500000 : 16000))
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        try {
            return audio ? ai.transcribeClip(new AudioInput(value,Boolean.TRUE.equals(englishSpeakers))) : ai.assessRisk(new TextInput(value));
        } catch (org.springframework.web.client.RestClientResponseException failure) {
            throw new ResponseStatusException(failure.getStatusCode());
        } catch (org.springframework.web.client.RestClientException failure) {
            throw new ResponseStatusException(HttpStatus.BAD_GATEWAY);
        }
    }

    @PostMapping("/api/mobile/devices/pair")
    DevicePairing pair(HttpServletRequest req, @RequestBody PairingInput input) {
        String owner=sessions.require(req,"citizen");
        if(input.label()==null || input.label().isBlank() || input.label().length()>80)
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        byte[] bytes=new byte[32];
        new SecureRandom().nextBytes(bytes);
        String token=Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
        UUID id=UUID.randomUUID();
        db.update("INSERT INTO core.mobile_devices(id,owner_name,label,token_hash) VALUES (?,?,?,?)",
            id,owner,input.label().trim(),hash(token));
        return new DevicePairing(id,input.label().trim(),token);
    }

    @PostMapping("/api/mobile/devices/{id}/revoke")
    Map<String,String> revoke(HttpServletRequest req,@PathVariable UUID id) {
        String owner=sessions.require(req,"citizen");
        int changed=db.update("UPDATE core.mobile_devices SET revoked_at=now() WHERE id=? AND owner_name=? AND revoked_at IS NULL",id,owner);
        if(changed==0) throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        return Map.of("status","ok");
    }

    record Feedback(UUID signalId, String choice) {}

    @org.springframework.transaction.annotation.Transactional
    @PostMapping("/api/mobile/feedback")
    Map<String,Object> feedback(HttpServletRequest req,@RequestBody Feedback input) {
        UUID device=pairedDevice(req,true);
        if(input.signalId()==null || input.choice()==null ||
           !Set.of("scam","known","genuine","unsure","family").contains(input.choice()))
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        UUID episode=db.query("""
            SELECT episode_id FROM core.device_signals WHERE device_id=? AND signal_id=?
            AND warned AND episode_id IS NOT NULL
            """,(r,n)->r.getObject(1,UUID.class),device,input.signalId()).stream().findFirst()
            .orElseThrow(()->new ResponseStatusException(HttpStatus.NOT_FOUND));
        if ("family".equals(input.choice())) {
            int changed=db.update("""
                UPDATE core.device_signals SET help_requested_at=now()
                WHERE device_id=? AND signal_id=? AND help_requested_at IS NULL
                """,device,input.signalId());
            if (changed>0 && db.update("""
                UPDATE core.mobile_alerts a SET acknowledged=false,created_at=now()
                FROM core.device_signals s,core.contacts c
                WHERE a.device_id=? AND a.device_id=s.device_id AND a.signal_id=s.signal_id AND s.episode_id=?
                  AND c.id=a.contact_id AND c.state='active'
                """,device,episode)==0) throw new ResponseStatusException(HttpStatus.CONFLICT);
        } else {
            db.update("UPDATE core.device_signals SET citizen_feedback=? WHERE device_id=? AND signal_id=?",
                input.choice(),device,input.signalId());
        }
        return Map.of("status","ok");
    }

    private static List<String> tags(DeviceSignal input) {
        return Arrays.asList(Objects.toString(input.detail(),"").split(","));
    }

    private static boolean appLabel(String value) {
        return value.matches("[A-Za-z][A-Za-z0-9 +.-]{1,39}");
    }

    private static String requestNote(String label) {
        return "payment app".equals(label) ? "The sender asked for payment." : "The sender asked to open "+label+".";
    }

    private Map<String,Object> requestedApp(UUID device,DeviceSignal input) {
        var label=input.detail().substring(7);
        UUID peer=input.contextSender();
        if (!appLabel(label) || peer==null || !"usage_access".equals(input.source()))
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        // Limit before matching so up to three unrelated events can intervene.
        var recent=db.query("""
            SELECT sender_ref,activity_note,observed_at FROM core.device_signals
            WHERE device_id=? AND observed_at BETWEEN ? AND ? AND signal_id<>?
              AND kind IN ('notification_event','app_foreground','unknown_call','notification_call','verification_event')
            ORDER BY observed_at DESC,id DESC LIMIT 4
            """,(r,n)->new Step(r.getObject(1,UUID.class),r.getString(2),r.getTimestamp(3).toInstant()),
            device,Timestamp.from(input.observedAt().minusSeconds(300)),Timestamp.from(input.observedAt()),input.signalId());
        String suffix=" · "+requestNote(label);
        for (var step:recent) {
            if (step.note()==null || !step.note().endsWith(suffix)) continue;
            if (!peer.equals(step.sender()) || !step.time().isBefore(input.observedAt())) break;
            String channel=step.note().split(" · ")[0];
            String summary="payment app".equals(label)
                ? "On "+channel+", the sender asked for payment. The user then opened a payment app."
                : "On "+channel+", the sender asked to open "+label+". The user then opened "+label+".";
            if ("payment".equals(input.appCategory())) summary+=" No payment is confirmed.";
            boolean duplicate=Boolean.TRUE.equals(db.queryForObject("""
                SELECT EXISTS(SELECT 1 FROM core.device_signals WHERE device_id=? AND episode_sender=?
                    AND activity_note=? AND warned AND observed_at BETWEEN ? AND ?)
                """,Boolean.class,device,peer,summary,Timestamp.from(step.time()),Timestamp.from(input.observedAt())));
            if (duplicate)
                return save(device,input.signalId(),null,new Decision(null,0,false,"Request already reported."));
            int score=60;
            if (input.reviewText()!=null && input.reviewText().length()<=16000) {
                try { score=Math.max(score,runReview(input.reviewText(),false).required("score").asInt()); }
                catch (ResponseStatusException unavailable) {
                    if (!unavailable.getStatusCode().is5xxServerError()) throw unavailable;
                }
            }
            var episode=episode(device,peer,step.time());
            db.update("UPDATE core.device_signals SET activity_note=?,episode_sender=?,episode_id=? WHERE device_id=? AND signal_id=?",
                summary,peer,episode,device,input.signalId());
            return save(device,input.signalId(),episode,new Decision(peer,score,true,summary+" Score "+score+"/100."));
        }
        return save(device,input.signalId(),null,new Decision(null,0,false,"No matching recent request."));
    }

    private record Step(UUID sender,String note,Instant time) {}

    private boolean auxiliary(DeviceSignal input) {
        return "verification_event".equals(input.kind()) ||
            ("app_foreground".equals(input.kind()) && "other".equals(input.appCategory()) && "remote".equals(input.detail()));
    }

    @org.springframework.transaction.annotation.Transactional
    @PostMapping("/api/mobile/signals")
    Map<String,Object> signal(HttpServletRequest req,@RequestBody DeviceSignal input) {
        UUID device = pairedDevice(req,true);
        if(input.signalId()==null || input.observedAt()==null || input.riskScore()<0 || input.riskScore()>100
            || !KINDS.contains(input.kind()) || !SOURCES.contains(input.source()) || !CATEGORIES.contains(input.appCategory()))
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        List<String> cues = input.cues() == null ? List.of() : input.cues();
        if (cues.size() > 5 || cues.stream().anyMatch(c -> c == null || !LABELS.containsKey(c)) ||
            (!cues.isEmpty() && (input.senderRef() == null || !"notification_event".equals(input.kind()))) ||
            (input.senderRef() != null && !COMMUNICATION.contains(input.kind()))) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        }
        if (auxiliary(input) && (input.contextSender()==null ||
            !("verification_event".equals(input.kind()) ? "notification_listener" : "usage_access").equals(input.source())))
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        boolean finalReview="screen_share".equals(input.kind()) && "manual".equals(input.source())
            && tags(input).contains("screen") && input.reviewText()!=null;
        if ("screen_share".equals(input.kind()) && input.senderRef()!=null && !finalReview)
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        if (finalReview || "manual".equals(input.source()) && "notification_event".equals(input.kind()) &&
            Arrays.asList(Objects.toString(input.detail(),"").split(",")).contains("screen")) {
            // Independently require a recent WhatsApp notification from this peer on this phone.
            if (input.senderRef()==null || !Boolean.TRUE.equals(db.queryForObject("""
                SELECT EXISTS(SELECT 1 FROM core.device_signals WHERE device_id=? AND sender_ref=?
                  AND source='notification_listener' AND incoming_message AND activity_note LIKE 'WhatsApp · %'
                  AND observed_at BETWEEN ? AND ?)
                """,Boolean.class,device,input.senderRef(),Timestamp.from(input.observedAt().minusSeconds(300)),
                Timestamp.from(input.observedAt())))) throw new ResponseStatusException(HttpStatus.CONFLICT);
        }
        var inserted = db.update("""
            INSERT INTO core.device_signals(device_id,signal_id,kind,source,observed_at,risk_score,app_category,sender_ref,cues)
            VALUES (?,?,?,?,?,0,?,?,?) ON CONFLICT(device_id,signal_id) DO NOTHING
            """,device,input.signalId(),input.kind(),input.source(),Timestamp.from(input.observedAt()),input.appCategory(),
            input.senderRef(),String.join(",", cues));
        if (inserted == 0) {
            return db.queryForObject("""
                SELECT risk_score, warned, reason FROM core.device_signals WHERE device_id=? AND signal_id=?
                """,(r,n) -> response(r.getInt(1),r.getBoolean(2),r.getString(3)),device,input.signalId());
        }
        if ("app_foreground".equals(input.kind()) && Objects.toString(input.detail(),"").startsWith("opened:"))
            return requestedApp(device,input);
        boolean payment = "app_foreground".equals(input.kind()) && "payment".equals(input.appCategory());
        UUID sender = payment || auxiliary(input) ? latestSender(device,input.observedAt()) : input.senderRef();
        if ((payment || auxiliary(input)) && input.contextSender()!=null && !input.contextSender().equals(sender)) sender=null;
        if (sender == null) {
            return save(device,input.signalId(),null,new Decision(null,0,false,"No eligible sender."));
        }
        UUID episode = episode(device,sender,input.observedAt());
        boolean reply = Boolean.TRUE.equals(input.reply()) || cues.stream().anyMatch(c -> c.startsWith("reply"));
        boolean incoming = "notification_event".equals(input.kind()) && !reply;
        db.update("""
            UPDATE core.device_signals SET activity_note=?,incoming_message=?,episode_id=?,episode_sender=?
            WHERE device_id=? AND signal_id=?
            """,note(input,cues,reply),incoming,episode,sender,device,input.signalId());
        if ("manual".equals(input.source()) && "notification_event".equals(input.kind()) && input.reviewText()==null)
            return save(device,input.signalId(),episode,new Decision(sender,0,false,"Screen context recorded."));
        boolean contextCall = finalReview || input.reviewText()!=null && Set.of("unknown_call","notification_call","call_state").contains(input.kind());
        if (auxiliary(input) && input.reviewText()==null)
            return save(device,input.signalId(),episode,new Decision(sender,0,false,"Activity recorded."));
        if (!auxiliary(input) && !contextCall && !incoming && !payment && !"notification_event".equals(input.kind()))
            return save(device,input.signalId(),episode,new Decision(sender,0,false,"Activity recorded."));
        int count = db.queryForObject("""
            SELECT count(DISTINCT observed_at) FROM core.device_signals
            WHERE device_id=? AND episode_id=? AND incoming_message AND observed_at BETWEEN ? AND ?
            """,Integer.class,device,episode,Timestamp.from(input.observedAt().minusSeconds(input.reviewText()==null ? 300 : 1800)),Timestamp.from(input.observedAt()));
        boolean urgentSms=incoming && input.reviewText()!=null && tags(input).contains("sms") &&
            tags(input).stream().anyMatch(Set.of("pressure","access","secret","apk","suspect")::contains);
        if (count < 2 && !urgentSms && !finalReview) {
            return save(device,input.signalId(),episode,new Decision(sender,0,false,"Waiting for another incoming message."));
        }
        try {
            var decision = input.reviewText() == null ? evaluate(device,input) : modelDecision(device,input);
            return save(device,input.signalId(),episode,decision);
        } catch(ResponseStatusException failed) {
            if (!failed.getStatusCode().is5xxServerError()) throw failed;
            // Keep the observed event and exact call linkage during an AI outage.
            return save(device,input.signalId(),episode,new Decision(sender,0,false,"Assessment unavailable. Activity recorded."));
        }
    }

    private UUID latestSender(UUID device,Instant time) {
        var rows = db.query("""
            SELECT sender_ref FROM core.device_signals WHERE device_id=? AND observed_at BETWEEN ? AND ?
            AND kind IN ('notification_event','notification_call','unknown_call','call_state')
            ORDER BY observed_at DESC,id DESC LIMIT 1
            """,(r,n) -> r.getObject(1,UUID.class),device,Timestamp.from(time.minusSeconds(300)),Timestamp.from(time));
        return rows.isEmpty() ? null : rows.getFirst();
    }

    private UUID episode(UUID device, UUID sender, Instant time) {
        return db.query("""
            SELECT episode_id FROM core.device_signals WHERE device_id=? AND episode_sender=?
            AND episode_id IS NOT NULL AND observed_at BETWEEN ? AND ? ORDER BY observed_at DESC LIMIT 1
            """,(r,n) -> r.getObject(1,UUID.class),device,sender,Timestamp.from(time.minusSeconds(1800)),
            Timestamp.from(time)).stream().findFirst().orElseGet(UUID::randomUUID);
    }

    private String note(DeviceSignal input,List<String> cues,boolean reply) {
        if ("screen_share".equals(input.kind())) return "WhatsApp screen · Review requested.";
        if ("verification_event".equals(input.kind())) return "A verification message arrived. No code was collected.";
        if (auxiliary(input)) return "A remote support app opened. Screen sharing is unconfirmed.";
        if ("app_foreground".equals(input.kind())) return "phonepe".equals(input.detail()) ?
            "PhonePe opened." : "A payment app opened.";
        if ("notification_call".equals(input.kind())) return "WhatsApp call notification appeared.";
        if ("unknown_call".equals(input.kind())) return "Incoming cellular call from an unsaved number.";
        if ("call_state".equals(input.kind())) {
            String detail = Objects.toString(input.detail(),"");
            if (detail.equals("connected")) return "Cellular line became active.";
            if (detail.matches("(cell|whatsapp|ended)_[0-9]{1,5}")) {
                var parts=detail.split("_");
                int seconds=Integer.parseInt(parts[1]);
                String label=switch(parts[0]) {
                    case "cell" -> "Cellular line still active after ";
                    case "ended" -> "Cellular line returned to idle after ";
                    default -> "WhatsApp call notification still present after ";
                };
                return label+seconds/60+" min "+seconds%60+" sec.";
            }
            if (input.detail()!=null && input.detail().matches("removed_[0-9]{1,5}")) {
                int seconds = Integer.parseInt(input.detail().substring(8));
                return "WhatsApp call notification cleared after " + seconds/60 + " min " + seconds%60 + " sec.";
            }
            return "WhatsApp call notification updated.";
        }
        boolean screen="manual".equals(input.source()) && Arrays.asList(Objects.toString(input.detail(),"").split(",")).contains("screen");
        if (reply) return screen ? "WhatsApp screen · apparent citizen reply." : "The citizen replied.";
        var facts = new ArrayList<String>();
        var tags = Arrays.asList(Objects.toString(input.detail(),"").split(","));
        if (tags.contains("cyber")) facts.add("claimed to represent the cyber cell");
        if (tags.contains("skype")) facts.add("mentioned Skype");
        if (tags.contains("video")) facts.add("mentioned a video call");
        if (tags.contains("apk")) facts.add("sent an Android installer link");
        else if (tags.contains("short")) facts.add("sent a shortened link");
        else if (tags.contains("suspect")) facts.add("sent a potentially misleading link");
        else if (tags.contains("link")) facts.add("sent a link");
        if (tags.contains("access")) facts.add("requested remote access or screen sharing");
        if (tags.contains("secret")) facts.add("requested sensitive information");
        if (cues.contains("isolation")) facts.add("asked for secrecy");
        if (cues.contains("payment_ask")) facts.add("asked for money");
        String channel=tags.contains("sms") ? "SMS" : tags.contains("wa") ? "WhatsApp" : tags.contains("tg") ? "Telegram" : "";
        if (!channel.isEmpty() && "notification_listener".equals(input.source()))
            for (String tag:tags) if (tag.startsWith("request:") && appLabel(tag.substring(8)))
                return channel+" · "+requestNote(tag.substring(8));
        String note=facts.isEmpty() ? "Message received from an unsaved number." : "The sender " + String.join(", ",facts) + ".";
        if (screen) return "WhatsApp screen · "+(facts.isEmpty() ? "Apparent incoming message." : "Estimated sender activity · "+String.join(", ",facts)+".");
        return channel.isEmpty() ? note : channel+" · "+note;
    }

    private UUID pairedDevice(HttpServletRequest req,boolean lock) {
        String value=req.getHeader("Authorization");
        if(value==null || !value.startsWith("Bearer ")) throw new ResponseStatusException(HttpStatus.UNAUTHORIZED);
        String sql="SELECT id FROM core.mobile_devices WHERE token_hash=? AND revoked_at IS NULL";
        return db.query(sql + (lock ? " FOR UPDATE" : ""),
            (r,n)->r.getObject(1,UUID.class),hash(value.substring(7))).stream().findFirst()
            .orElseThrow(()->new ResponseStatusException(HttpStatus.UNAUTHORIZED));
    }

    record CallClip(UUID callId,String audio,Boolean diagnostics) {}
    private record ObservedCall(UUID sender,UUID episode) {}

    @PostMapping("/api/mobile/call-clip")
    Map<String,Object> analyseClip(HttpServletRequest req,@RequestBody CallClip input,
                                   jakarta.servlet.http.HttpServletResponse http) {
        UUID device=pairedDevice(req,false);
        if(input.callId()==null) throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        var call=db.query("""
            SELECT sender_ref,episode_id FROM core.device_signals
            WHERE device_id=? AND signal_id=? AND sender_ref IS NOT NULL AND episode_id IS NOT NULL
              AND ((kind='unknown_call' AND source='call_screening') OR
                   (kind='notification_call' AND source='notification_listener'))
              AND observed_at BETWEEN now()-interval '30 minutes' AND now()+interval '10 seconds'
            """,(r,n)->new ObservedCall(r.getObject(1,UUID.class),r.getObject(2,UUID.class)),device,input.callId())
            .stream().findFirst().orElseThrow(()->new ResponseStatusException(HttpStatus.CONFLICT));
        UUID signal=UUID.nameUUIDFromBytes(("call-review:"+input.callId()).getBytes(StandardCharsets.UTF_8));
        var prior=previousDecision(device,signal);
        if(prior.isPresent()) return prior.get();

        // Avoid blocking other phone events during speech processing and scoring.
        Instant transcriptionStarted=Instant.now();
        String transcript=runReview(input.audio(),true,true).required("text").asString();
        Instant scoringStarted=Instant.now();
        final JsonNode verdict;
        try {
            verdict=runReview(transcript,false);
        } catch (ResponseStatusException failure) {
            if (!Boolean.TRUE.equals(input.diagnostics()) || !failure.getStatusCode().is5xxServerError()) throw failure;
            pairedDevice(req,false);
            http.setStatus(502);
            return Map.of("status","unscored","preview",Map.of("transcript",transcript,
                "transcriptionStarted",transcriptionStarted.toString(),"scoringStarted",scoringStarted.toString()));
        }
        Instant scoringFinished=Instant.now();
        return transactions.execute(status -> {
            pairedDevice(req,true);
            var existing=previousDecision(device,signal);
            if(existing.isPresent()) return existing.get();
            String summary=verdict.required("summary").asString();
            var decision=storeCall(device,signal,call.sender(),call.episode(),verdict,
                "AI call summary: "+summary,transcript);
            if (!Boolean.TRUE.equals(input.diagnostics())) return decision;
            // Never persist the private preview or return it on a replay.
            var response=new HashMap<>(decision);
            response.put("preview",Map.of("transcript",transcript,"summary",summary,
                "transcriptionStarted",transcriptionStarted.toString(),
                "scoringStarted",scoringStarted.toString(),"scoringFinished",scoringFinished.toString()));
            return response;
        });
    }

    private Optional<Map<String,Object>> previousDecision(UUID device,UUID signal) {
        return db.query("""
            SELECT risk_score,warned,reason FROM core.device_signals WHERE device_id=? AND signal_id=?
            """,(r,n)->response(r.getInt(1),r.getBoolean(2),r.getString(3)),device,signal).stream().findFirst();
    }

    record RecentCall(UUID callId,String time,String kind) {}
    record RecordingReview(UUID deviceId,UUID callId,UUID signalId,String text,Boolean shareTranscript) {}

    private void checkOwner(String owner, UUID device, boolean lock) {
        if (device==null || db.queryForList("SELECT id FROM core.mobile_devices WHERE id=? AND owner_name=? AND revoked_at IS NULL"+
            (lock ? " FOR UPDATE" : ""),device,owner).isEmpty()) throw new ResponseStatusException(HttpStatus.FORBIDDEN);
    }

    @GetMapping("/api/mobile/devices/{id}/calls")
    List<RecentCall> recentCalls(HttpServletRequest req,@PathVariable UUID id) {
        checkOwner(sessions.require(req,"citizen"),id,false);
        return db.query("""
            SELECT signal_id,observed_at,kind FROM core.device_signals WHERE device_id=?
            AND sender_ref IS NOT NULL AND episode_id IS NOT NULL
            AND ((kind='unknown_call' AND source='call_screening') OR (kind='notification_call' AND source='notification_listener'))
            AND observed_at BETWEEN now()-interval '24 hours' AND now()+interval '10 seconds'
            ORDER BY observed_at DESC LIMIT 30
            """,(r,n)->new RecentCall(r.getObject(1,UUID.class),r.getTimestamp(2).toInstant().toString(),r.getString(3)),id);
    }

    // A paired phone can check only its own recent, identified incoming cellular call.
    private UUID requireShieldCall(HttpServletRequest req, UUID callId) {
        UUID device=pairedDevice(req,false);
        if(callId==null) throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        if(db.queryForList("""
            SELECT signal_id FROM core.device_signals WHERE device_id=? AND signal_id=?
            AND kind='unknown_call' AND source='call_screening' AND sender_ref IS NOT NULL
            AND episode_id IS NOT NULL AND observed_at BETWEEN now()-interval '24 hours' AND now()+interval '10 seconds'
            """,device,callId).isEmpty()) throw new ResponseStatusException(HttpStatus.CONFLICT);
        return device;
    }

    @PostMapping("/api/mobile/recording-review")
    Map<String,Object> reviewRecording(HttpServletRequest req,@RequestBody RecordingReview input) {
        final String owner;
        if(req.getHeader("Authorization")==null) owner=sessions.require(req,"citizen");
        else {
            UUID paired=requireShieldCall(req,input.callId());
            if(!paired.equals(input.deviceId())) throw new ResponseStatusException(HttpStatus.FORBIDDEN);
            owner=db.queryForObject("SELECT owner_name FROM core.mobile_devices WHERE id=?",String.class,paired);
        }
        if(input.signalId()==null || input.text()==null || input.text().isBlank() || input.text().length()>160000)
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        UUID device=input.deviceId();
        boolean linked=input.callId()!=null;
        if(!linked && Boolean.TRUE.equals(input.shareTranscript())) throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        ObservedCall call;
        String context="";
        if(linked) {
            checkOwner(owner,device,false);
            call=db.query("""
                SELECT sender_ref,episode_id FROM core.device_signals WHERE device_id=? AND signal_id=?
                AND sender_ref IS NOT NULL AND episode_id IS NOT NULL
                AND ((kind='unknown_call' AND source='call_screening') OR (kind='notification_call' AND source='notification_listener'))
                AND observed_at BETWEEN now()-interval '24 hours' AND now()+interval '10 seconds'
                """,(r,n)->new ObservedCall(r.getObject(1,UUID.class),r.getObject(2,UUID.class)),device,input.callId())
                .stream().findFirst().orElseThrow(()->new ResponseStatusException(HttpStatus.CONFLICT));
            var prior=previousDecision(device,input.signalId());
            if(prior.isPresent()) return prior.get();
            var notes=db.queryForList("""
                SELECT activity_note FROM core.device_signals WHERE device_id=? AND episode_id=?
                AND activity_note IS NOT NULL AND source<>'manual' ORDER BY observed_at DESC LIMIT 15
                """,String.class,device,call.episode());
            context="Observed activity, latest first:\n"+String.join("\n",notes)+"\nRecorded speech:\n";
        } else call=null;
        JsonNode result;
        try { result=ai.assessRisk(new TextInput(context+input.text())); }
        catch(org.springframework.web.client.RestClientException e) { throw new ResponseStatusException(HttpStatus.BAD_GATEWAY); }
        String summary=result.required("summary").asString();
        if(!linked) {
            int score=result.required("score").asInt();
            return Map.of("riskScore",score,"warning",score>=60,"reason",result.required("reason").asString(),"summary",summary);
        }
        return transactions.execute(status -> {
            checkOwner(owner,device,true);
            var prior=previousDecision(device,input.signalId());
            if(prior.isPresent()) return prior.get();
            var decision=storeCall(device,input.signalId(),call.sender(),call.episode(),result,
                "AI call summary: "+summary,Boolean.TRUE.equals(input.shareTranscript()) ? input.text() : null);
            var response=new HashMap<>(decision);
            response.put("summary",summary);
            return response;
        });
    }

    record CallReview(UUID deviceId,UUID signalId,String text,String summary, Boolean shareTranscript) {}

    @org.springframework.transaction.annotation.Transactional
    @PostMapping("/api/mobile/review-call")
    Map<String,Object> reviewCall(HttpServletRequest req,@RequestBody CallReview input) {
        String owner = sessions.require(req,"citizen");
        UUID device = input.deviceId();
        if (input.signalId()==null || input.summary()==null || input.summary().isBlank() || input.summary().length()>350)
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        if (db.queryForList("SELECT id FROM core.mobile_devices WHERE id=? AND owner_name=? AND revoked_at IS NULL FOR UPDATE",
            device,owner).isEmpty()) throw new ResponseStatusException(HttpStatus.FORBIDDEN);
        var prior=previousDecision(device,input.signalId());
        if(prior.isPresent()) return prior.get();
        Instant now = Instant.now();
        UUID sender = db.query("""
            SELECT sender_ref FROM core.device_signals WHERE device_id=? AND sender_ref IS NOT NULL
            AND kind IN ('unknown_call','notification_call') AND observed_at BETWEEN ? AND ?
            ORDER BY observed_at DESC LIMIT 1
            """,(r,n)->r.getObject(1,UUID.class),device,Timestamp.from(now.minusSeconds(1800)),Timestamp.from(now))
            .stream().findFirst().orElseThrow(()->new ResponseStatusException(HttpStatus.CONFLICT));
        var result = runReview(input.text(),false);
        return storeCall(device,input.signalId(),sender,episode(device,sender,now),result,
            "Citizen’s call summary: " + input.summary().strip(),
            Boolean.TRUE.equals(input.shareTranscript()) ? input.text().strip() : null);
    }

    private Map<String,Object> storeCall(UUID device,UUID signal,UUID sender,UUID episode,
                                         JsonNode result,String note,String transcript) {
        int score=result.required("score").asInt();
        boolean warn=score>=60;
        db.update("""
            INSERT INTO core.device_signals(device_id,signal_id,kind,source,observed_at,risk_score,app_category,
                sender_ref,episode_id,activity_note,episode_sender,shared_transcript)
            VALUES (?,?,'call_state','manual',now(),?,'unknown',?,?,?,?,?)
            """,device,signal,score,sender,episode,warn ? note : null,sender,warn ? transcript : null);
        String summary="Call review · "+result.required("reason").asString().replace('_',' ')+" · Score "+score+"/100";
        return save(device,signal,episode,new Decision(sender,score,warn,summary));
    }

    private Map<String,Object> save(UUID device, UUID signal, UUID episode, Decision decision) {
        db.update("""
            UPDATE core.device_signals SET risk_score=?,warned=?,reason=? WHERE device_id=? AND signal_id=?
            """,decision.score(),decision.warn(),decision.reason(),device,signal);
        if (decision.warn()) {
            db.update("""
                UPDATE core.mobile_alerts a SET summary=?,risk_score=?,acknowledged=false,created_at=now()
                FROM core.device_signals s WHERE a.device_id=? AND s.device_id=a.device_id
                AND s.signal_id=a.signal_id AND s.episode_id=?
                """,decision.reason(),decision.score(),device,episode);
            db.update("""
                INSERT INTO core.mobile_alerts(device_id,contact_id,signal_id,summary,risk_score)
                SELECT ?,c.id,?,?,? FROM core.contacts c
                WHERE citizen=(SELECT owner_name FROM core.mobile_devices WHERE id=?) AND state='active'
                AND NOT EXISTS (SELECT 1 FROM core.mobile_alerts a JOIN core.device_signals s
                  ON s.device_id=a.device_id AND s.signal_id=a.signal_id
                  WHERE a.contact_id=c.id AND s.episode_id=?)
                ON CONFLICT DO NOTHING
                """,device,signal,decision.reason(),decision.score(),device,episode);
        }
        return response(decision.score(),decision.warn(),decision.reason());
    }

    private static final Set<String> COMMUNICATION = Set.of("screen_share","call_state","unknown_call","notification_call","notification_event");
    private static final Map<String,String> LABELS = Map.of(
        "authority","a message claimed authority", "fear_or_reward","a message used a threat or promised reward",
        "isolation","a message asked for secrecy", "payment_ask","a message asked for money",
        "reply","the citizen replied", "reply_intent","the citizen indicated willingness to pay",
        "reply_declined","the citizen declined to pay");
    private static final Map<String,Integer> WEIGHTS = Map.of("authority",12,"fear_or_reward",16,"isolation",18,"payment_ask",25);
    record Decision(UUID sender, int score, boolean warn, String reason) {}
    private record Event(UUID sender,String kind,String cues,Instant time) {}
    private static Map<String,Object> response(int score,boolean warn,String reason) {
        return Map.of("status","ok","riskScore",score,"warning",warn,"reason",reason);
    }

    Decision modelDecision(UUID device, DeviceSignal input) {
        boolean payment = "app_foreground".equals(input.kind()) && "payment".equals(input.appCategory());
        if (!payment && !auxiliary(input) && !COMMUNICATION.contains(input.kind()))
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        UUID sender = payment || auxiliary(input) ? latestSender(device,input.observedAt()) : input.senderRef();
        if (sender == null) return new Decision(null,0,false,"No eligible sender.");
        if (input.reviewText().length()>16000) throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        var result = runReview(input.reviewText(),false);
        int score = result.required("score").asInt();
        String reason = result.required("reason").asString().replace('_',' ');
        String summary = "Context assessment · " + reason + " · Score " + score + "/100. " +
            result.required("summary").asString();
        // A completed screen review replaces any earlier preview warning in the same family card.
        boolean warn = "screen_share".equals(input.kind()) ? score >= 60
            : shouldWarn(device,sender,input.observedAt(),score,payment);
        return new Decision(sender,score,warn,summary);
    }

    private boolean shouldWarn(UUID device, UUID sender, Instant time, int score, boolean payment) {
        return score >= 60 && !Boolean.TRUE.equals(db.queryForObject("""
            SELECT EXISTS(SELECT 1 FROM core.device_signals
              WHERE device_id=? AND episode_sender=? AND warned AND observed_at BETWEEN ? AND ?
                AND (?=false OR kind='app_foreground'))
            """,Boolean.class,device,sender,Timestamp.from(time.minusSeconds(300)),Timestamp.from(time),payment));
    }

    private Decision evaluate(UUID device,DeviceSignal input) {
        var quiet = new Decision(null,0,false,"Insufficient conversation evidence.");
        boolean payment = "app_foreground".equals(input.kind()) && "payment".equals(input.appCategory());
        if (!payment && input.senderRef() == null) return quiet;
        Timestamp end = Timestamp.from(input.observedAt());
        Timestamp start = Timestamp.from(input.observedAt().minusSeconds(300));
        var events = db.query("""
            SELECT sender_ref,kind,cues,observed_at FROM core.device_signals
            WHERE device_id=? AND observed_at BETWEEN ? AND ?
              AND kind IN ('unknown_call','notification_call','notification_event')
            ORDER BY observed_at,id
            """,(r,n) -> new Event(r.getObject(1,UUID.class),r.getString(2),r.getString(3),r.getTimestamp(4).toInstant()),
            device,start,end);
        if (events.isEmpty()) return quiet;
        UUID sender = payment ? events.getLast().sender() : input.senderRef();
        if (sender == null) return quiet;
        var evidence = new ArrayList<Scorer.Evidence>();
        var seen = new HashSet<String>();
        var steps = new ArrayList<String>();
        int replyAdjustment = 0;
        for (var event : events) {
            if (!sender.equals(event.sender())) continue;
            if (steps.isEmpty()) steps.add(event.time() + " — notification from an unsaved number");
            if (event.kind().endsWith("call") && seen.add("call")) steps.add(event.time() + " — incoming call observed");
            for (String cue : event.cues().split(",")) {
                if ("reply_intent".equals(cue)) replyAdjustment = 5;
                if ("reply_declined".equals(cue)) replyAdjustment = -5;
                if (!LABELS.containsKey(cue) || !seen.add(cue)) continue;
                steps.add(event.time() + " — " + LABELS.get(cue));
                if (WEIGHTS.containsKey(cue)) evidence.add(new Scorer.Evidence(cue,WEIGHTS.get(cue)));
            }
        }
        if (evidence.isEmpty()) return quiet;
        int score = new Scorer(7,12,100).scores(evidence).getLast();
        if (payment) {
            boolean previouslyObserved = Boolean.TRUE.equals(db.queryForObject("""
                SELECT EXISTS(SELECT 1 FROM core.device_signals WHERE device_id=? AND sender_ref=? AND observed_at < ?)
                """,Boolean.class,device,sender,start));
            score = Math.min(100,score + (previouslyObserved ? 15 : 20));
            steps.add(input.observedAt() + " — a payment app opened");
        }
        score = Math.clamp(score + replyAdjustment, 0, 100);
        boolean warned = shouldWarn(device,sender,input.observedAt(),score,payment);
        return new Decision(sender,score,warned,String.join(". ",steps) + ". Score " + score + "/100.");
    }

    private static String hash(String value) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(value.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException impossible) { throw new IllegalStateException(impossible); }
    }
}
