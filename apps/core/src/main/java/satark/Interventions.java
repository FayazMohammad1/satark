package satark;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.*;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
class Interventions {
    record Contact(UUID id, String citizen, String family, String state, String phone) {}
    record ActivityEntry(String time, String kind, String note, String transcript) {}
    record Alert(UUID id, String citizen, String summary, String created, boolean acknowledged, List<ActivityEntry> events) {}
    record Payment(String decision, String reason, String cooldownUntil, List<Contact> contacts) {}
    private final JdbcTemplate db;
    private final FamilyChannels channels;

    Interventions(JdbcTemplate db, FamilyChannels channels) { this.db=db; this.channels=channels; }

    private static ResponseStatusException missing() { return new ResponseStatusException(HttpStatus.NOT_FOUND); }

    void audit(String actor, String action, UUID subject) {
        db.update("INSERT INTO core.intervention_audit(actor,action,subject) VALUES (?,?,?)",actor,action,subject);
    }

    String owned(UUID id, String owner) {
        return db.query("SELECT status FROM core.conversations WHERE id=? AND owner_name=?",
            (r,n) -> r.getString(1),id,owner).stream().findFirst().orElseThrow(Interventions::missing);
    }

    List<Contact> contacts(String username) {
        return db.query("""
            SELECT id,citizen,family,state FROM core.contacts
            WHERE (citizen=? OR family=?) AND state<>'revoked' ORDER BY citizen,family
            """, (r,n) -> new Contact(r.getObject(1,UUID.class),r.getString(2),r.getString(3),r.getString(4),
                "active".equals(r.getString(4)) ? channels.phone(r.getString(3)) : ""),username,username);
    }

    @Transactional
    public void invite(String citizen, String family) {
        db.queryForObject("SELECT username FROM core.accounts WHERE username=? FOR UPDATE",String.class,citizen);
        if (!db.queryForObject("SELECT EXISTS(SELECT 1 FROM core.accounts WHERE username=? AND role='family')",Boolean.class,family))
            throw missing();
        var current = contacts(citizen);
        if (current.stream().anyMatch(c -> c.family.equals(family))) return;
        if (current.size() >= 3) throw new ResponseStatusException(HttpStatus.CONFLICT,"Trusted Circle is full");
        UUID id = db.queryForObject("INSERT INTO core.contacts(citizen,family,state) VALUES (?,?,'pending') RETURNING id",
            UUID.class,citizen,family);
        audit(citizen,"invite",id);
    }

    @Transactional
    public void consent(String actor, UUID id, boolean accept) {
        var rows = db.queryForList("SELECT citizen,family,state FROM core.contacts WHERE id=? FOR UPDATE",id);
        if (rows.isEmpty()) throw missing();
        var row = rows.getFirst();
        if (!actor.equals(row.get("family")) && (accept || !actor.equals(row.get("citizen")))) throw missing();
        String state = accept ? "active" : "revoked";
        if (state.equals(row.get("state"))) return;
        if (accept && !"pending".equals(row.get("state"))) throw new ResponseStatusException(HttpStatus.CONFLICT);
        db.update("UPDATE core.contacts SET state=? WHERE id=?",state,id);
        audit(actor,state,id);
    }

    // Called inside the same transaction that commits the qualifying score.
    void observe(UUID id, int score, String stage, InterventionPolicy.Reason reason) {
        if (reason != InterventionPolicy.Reason.high_risk && reason != InterventionPolicy.Reason.payment_after_isolation) return;
        String evidence = reason == InterventionPolicy.Reason.payment_after_isolation ?
            "A request for money followed pressure to keep the conversation secret." :
            "The conversation crossed the high-risk threshold at the " + stage.replace('_',' ') + " stage.";
        int added = db.update("""
            INSERT INTO core.incidents(conversation_id,summary)
            SELECT id,? FROM core.conversations WHERE id=? AND owner_name IS NOT NULL
            ON CONFLICT DO NOTHING
            """, evidence + " Score " + score + "/100.",id);
        if (added == 1) {
            audit("core","armed",id);
            distribute(id);
        }
    }

    private void distribute(UUID id) {
        var recipients = db.queryForList("""
            SELECT t.id,t.family FROM core.contacts t JOIN core.conversations c ON c.owner_name=t.citizen
            WHERE c.id=? AND t.state='active' ORDER BY t.id FOR UPDATE OF t
            """,id);
        for (var contact : recipients) {
            var ids = db.queryForList("""
                INSERT INTO core.family_alerts(conversation_id,contact_id) VALUES (?,?)
                ON CONFLICT DO NOTHING RETURNING id
                """,UUID.class,id,contact.get("id"));
            if (ids.isEmpty()) continue;
            UUID alert = ids.getFirst();
            audit("core","family_alert",alert);
            for (String channel : channels.enabled((String)contact.get("family"))) {
                db.update("INSERT INTO core.alert_deliveries(alert_id,channel) VALUES (?,?)",alert,channel);
            }
        }
    }

    @Transactional
    public void request(String citizen, UUID id) {
        owned(id,citizen);
        if (!db.queryForObject("SELECT EXISTS(SELECT 1 FROM core.incidents WHERE conversation_id=?)",Boolean.class,id))
            throw new ResponseStatusException(HttpStatus.CONFLICT,"No qualifying intervention");
        distribute(id);
    }

    List<Alert> alerts(String family) {
        Map<UUID,Alert> inbox = new LinkedHashMap<>();
        db.query("""
            WITH inbox AS (
                SELECT a.id,t.citizen,i.summary,a.created,a.acknowledged,NULL::uuid device_id,NULL::uuid episode_id
                FROM core.family_alerts a JOIN core.contacts t ON t.id=a.contact_id
                JOIN core.incidents i USING(conversation_id)
                WHERE t.family=? AND t.state='active'
                UNION ALL
                SELECT a.id,t.citizen,a.summary,a.created_at,a.acknowledged,a.device_id,s.episode_id
                FROM core.mobile_alerts a JOIN core.contacts t ON t.id=a.contact_id
                JOIN core.mobile_devices d ON d.id=a.device_id AND d.owner_name=t.citizen
                JOIN core.device_signals s ON s.device_id=d.id AND s.signal_id=a.signal_id
                WHERE t.family=? AND t.state='active' AND d.revoked_at IS NULL
            )
            SELECT i.*,e.observed_at,e.kind,e.activity_note,coalesce(e.shared_transcript,'') transcript FROM inbox i
            LEFT JOIN LATERAL (
                SELECT id,observed_at,kind,activity_note,shared_transcript FROM core.device_signals
                WHERE device_id=i.device_id AND episode_id=i.episode_id AND activity_note IS NOT NULL
                UNION ALL
                SELECT id,help_requested_at,'help','The citizen requested a call. Please contact them now.',NULL
                FROM core.device_signals WHERE device_id=i.device_id AND episode_id=i.episode_id AND help_requested_at IS NOT NULL
            ) e ON true
            ORDER BY i.created DESC,i.id,e.observed_at,e.id
            """,r -> {
                UUID id = r.getObject("id",UUID.class);
                if (!inbox.containsKey(id)) inbox.put(id,new Alert(id,r.getString("citizen"),r.getString("summary"),
                    r.getTimestamp("created").toInstant().toString(),r.getBoolean("acknowledged"),new ArrayList<>()));
                if (r.getString("activity_note") != null) inbox.get(id).events().add(new ActivityEntry(
                    r.getTimestamp("observed_at").toInstant().toString(),r.getString("kind"),r.getString("activity_note"),r.getString("transcript")));
            },family,family);
        return List.copyOf(inbox.values());
    }

    @Transactional
    public void acknowledge(String actor,UUID id) {
        var existing = db.queryForList("""
            SELECT a.acknowledged FROM core.family_alerts a JOIN core.contacts t ON t.id=a.contact_id
            WHERE a.id=? AND t.family=? AND t.state='active'
            UNION ALL
            SELECT a.acknowledged FROM core.mobile_alerts a JOIN core.contacts t ON t.id=a.contact_id
            WHERE a.id=? AND t.family=? AND t.state='active'
            """,Boolean.class,id,actor,id,actor);
        if (existing.isEmpty()) throw missing();
        if (!existing.getFirst()) {
            int changed=db.update("UPDATE core.family_alerts SET acknowledged=true WHERE id=?",id);
            if(changed==0) db.update("UPDATE core.mobile_alerts SET acknowledged=true WHERE id=?",id);
            audit(actor,"acknowledged",id);
        }
    }

    @Transactional
    public Payment check(String actor, UUID id, String payee, boolean start) {
        String status = owned(id,actor);
        if (!"new@demo".equals(payee) && !"known@demo".equals(payee)) throw Intake.invalid();
        var incidents = db.queryForList("SELECT summary,cooldown_until FROM core.incidents WHERE conversation_id=? FOR UPDATE",id);
        if (incidents.isEmpty() && !"complete".equals(status))
            return new Payment("pending","Finish analysing this conversation first.","",List.of());
        if (incidents.isEmpty() || "known@demo".equals(payee))
            return new Payment("allow","The simulated payment can proceed.","",List.of());
        var row = incidents.getFirst();
        var until = (Timestamp)row.get("cooldown_until");
        if (start && until == null) {
            until = db.queryForObject("""
                UPDATE core.incidents SET cooldown_until=now()+interval '10 minutes' WHERE conversation_id=? RETURNING cooldown_until
                """,Timestamp.class,id);
            audit(actor,"cooldown_started",id);
        }
        boolean elapsed = until != null && !until.toInstant().isAfter(Instant.now());
        return new Payment(elapsed ? "allow" : "pause", elapsed ? "The ten-minute cooling-off period has ended." :
            (String)row.get("summary"),until == null ? "" : until.toInstant().toString(),
            contacts(actor).stream().filter(c -> c.state.equals("active")).toList());
    }
}
