package satark;

import java.io.IOException;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;

@Component
class AlertDispatcher {
    private final JdbcTemplate db;
    private final TransactionTemplate tx;
    private final FamilyChannels channels;
    private final Interventions interventions;
    AlertDispatcher(JdbcTemplate db, TransactionTemplate tx, FamilyChannels channels, Interventions interventions) {
        this.db=db; this.tx=tx; this.channels=channels; this.interventions=interventions;
    }

    @Scheduled(fixedDelay=2000)
    void dispatch() {
        tx.executeWithoutResult(t -> {
            // Serialize delivery with revocation. Skip locked work so other workers can make progress.
            var rows=db.queryForList("""
                SELECT d.alert_id,d.channel,d.attempts,t.citizen,t.family,t.state,i.summary
                FROM core.alert_deliveries d JOIN core.family_alerts a ON a.id=d.alert_id
                JOIN core.contacts t ON t.id=a.contact_id JOIN core.incidents i ON i.conversation_id=a.conversation_id
                WHERE d.state='queued' AND d.next_attempt<=now()
                ORDER BY d.next_attempt,d.alert_id LIMIT 1 FOR UPDATE OF d,t SKIP LOCKED
                """);
            if (rows.isEmpty()) return;
            var row=rows.getFirst();
            UUID id=(UUID)row.get("alert_id");
            String channel=(String)row.get("channel"), family=(String)row.get("family");
            String state="cancelled";
            if ("active".equals(row.get("state")) && channels.enabled(family).contains(channel)) {
                try {
                    channels.deliver(channel,family,"Satark alert for "+row.get("citizen")+". "+row.get("summary"));
                    state="sent";
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    throw new IllegalStateException("Alert delivery interrupted",e);
                } catch (IOException | RuntimeException e) {
                    state=(int)row.get("attempts") >= 2 ? "failed" : "queued";
                }
            }
            db.update("""
                UPDATE core.alert_deliveries SET state=?,attempts=attempts+1,next_attempt=now()+interval '30 seconds'
                WHERE alert_id=? AND channel=?
                """,state,id,channel);
            interventions.audit("core",channel+"_"+state,id);
        });
    }
}
