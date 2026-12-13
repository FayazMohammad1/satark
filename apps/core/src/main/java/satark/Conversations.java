package satark;

import java.util.*;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.client.RestClientResponseException;
import org.springframework.web.server.ResponseStatusException;
import satark.client.InternalApi;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

@Service
class Conversations {
    private final JdbcTemplate db;
    private final TransactionTemplate tx;
    private final InternalApi ai;
    private final BlobStore blobs;
    private final ObjectMapper json;
    private final EventPublisher events;
    private final Intake intake;
    private final Scorer scorer;
    private final InterventionPolicy interventions;
    private final Interventions actions;
    private final Object[] locks = new Object[64];

    Conversations(JdbcTemplate db, TransactionTemplate tx, InternalApi ai, BlobStore blobs, ObjectMapper json,
                  EventPublisher events, Intake intake, Interventions actions, @Value("${risk.orderedIsolationBonus}") int isolation,
                  @Value("${risk.orderedPaymentBonus}") int payment, @Value("${risk.cap}") int cap,
                  @Value("${risk.warningAbove}") int warningAbove, @Value("${risk.highRiskAbove}") int highRiskAbove) {
        this.db=db; this.tx=tx; this.ai=ai; this.blobs=blobs; this.json=json;
        this.events=events; this.intake=intake; this.scorer=new Scorer(isolation,payment,cap);
        this.actions = actions;
        this.interventions = new InterventionPolicy(warningAbove, highRiskAbove);
        Arrays.setAll(locks, i -> new Object());
    }

    UUID create(Upload input, String channel, String owner) {
        Upload upload = intake.validate(input);
        JsonNode normalized;
        try { normalized = ai.normalize(upload).required("messages"); }
        catch (RestClientResponseException e) {
            if (e.getStatusCode().value() == 422) throw Intake.invalid();
            throw new ResponseStatusException(HttpStatus.BAD_GATEWAY);
        }
        UUID id = UUID.randomUUID();
        String key = "imports/" + id;
        blobs.put(key, Intake.bytes(upload), switch (upload.kind()) {
            case "png","jpeg" -> "image/" + upload.kind();
            case "wav" -> "audio/wav";
            default -> "text/plain; charset=utf-8";
        });
        try {
            tx.executeWithoutResult(t -> {
                db.update("INSERT INTO core.conversations(id,channel,blob_key,owner_name) VALUES (?,?,?,?)", id,channel,key,owner);
                int ordinal = 0;
                for (var m : normalized) db.update("""
                    INSERT INTO core.messages(conversation_id,ordinal,message_id,sender,text,ts) VALUES (?,?,?,?,?,?)
                    """, id,ordinal++,str(m,"message_id"),str(m,"sender"),str(m,"text"),str(m,"ts"));
            });
        } catch (RuntimeException e) { blobs.remove(key); throw e; }
        return id;
    }

    static String str(JsonNode node, String key) { return node.required(key).asString(); }

    record Frame(Map<String,Object> message, JsonNode label, int score, InterventionPolicy.Reason intervention) {}
    record Analysis(UUID id, String status, int score, String stage, List<Frame> frames) {}

    Analysis snapshot(UUID id) {
        // One read snapshot for both frames and terminal status.
        var rows = db.queryForList("""
            SELECT c.status,c.current_stage,c.risk_score,m.message_id,m.sender,m.text,m.ts,m.label_json,m.score
            FROM core.conversations c LEFT JOIN core.messages m ON m.conversation_id=c.id AND m.label_json IS NOT NULL
            WHERE c.id=? ORDER BY m.ordinal
            """, id);
        if (rows.isEmpty()) throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        var frames = new ArrayList<Frame>();
        var history = interventions.new History();
        for (var r : rows) {
            if (r.get("label_json") == null) continue;
            var message = new HashMap<String,Object>();
            for (String name : List.of("message_id","sender","text","ts")) message.put(name,r.get(name));
            var label = json.readTree((String)r.get("label_json"));
            int score = (int)r.get("score");
            frames.add(new Frame(message, label, score, history.advance(str(label, "stage"), score)));
        }
        var head=rows.getFirst();
        return new Analysis(id,(String)head.get("status"),(int)head.get("risk_score"),(String)head.get("current_stage"),frames);
    }

    Analysis analyze(UUID id) {
        synchronized (locks[Math.floorMod(id.hashCode(),locks.length)]) {
            var current = snapshot(id);
            if (current.status.equals("complete")) return current;
            var messages = db.queryForList("SELECT message_id,sender,text,ts FROM core.messages WHERE conversation_id=? ORDER BY ordinal", id);
            var labels = ai.label(Map.of("messages",messages)).required("labels");
            if (labels.size() != messages.size()) throw new ResponseStatusException(HttpStatus.BAD_GATEWAY);
            var evidence = new ArrayList<Scorer.Evidence>();
            for (int n=0;n<labels.size();n++) {
                var label = labels.get(n);
                if (!str(label,"message_id").equals(messages.get(n).get("message_id")))
                    throw new ResponseStatusException(HttpStatus.BAD_GATEWAY);
                evidence.add(new Scorer.Evidence(str(label,"stage"),label.required("risk_delta").asInt()));
            }
            var scores = scorer.scores(evidence);
            var history = interventions.new History();
            for (var frame : current.frames()) history.advance(str(frame.label(),"stage"), frame.score());
            for (int n=current.frames.size();n<labels.size();n++) {
                int ordinal=n, score=scores.get(n);
                var label=labels.get(n);
                var item=evidence.get(n);
                var reason = history.advance(item.stage(),score);
                String status = n+1 == labels.size() ? "complete" : "analyzing";
                String[] tactics=json.treeToValue(label.required("tactics"),String[].class);
                tx.executeWithoutResult(t -> {
                    db.update("UPDATE core.messages SET label_json=?,stage=?,risk_delta=?,score=?,tactics=? WHERE conversation_id=? AND ordinal=?",
                        label.toString(),item.stage(),item.delta(),score,tactics,id,ordinal);
                    db.update("UPDATE core.conversations SET risk_score=?,current_stage=?,status=? WHERE id=?",score,item.stage(),status,id);
                    actions.observe(id,score,item.stage(),reason);
                });
                events.publish(id);
            }
            return snapshot(id);
        }
    }
}
