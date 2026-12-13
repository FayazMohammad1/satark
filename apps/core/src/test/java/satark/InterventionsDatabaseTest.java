package satark;

import java.util.UUID;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.*;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.server.ResponseStatusException;
import org.testcontainers.postgresql.PostgreSQLContainer;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class InterventionsDatabaseTest {
    @Test void upgradeConsentOwnershipPaymentAndDeliveryRetries() throws Exception {
        try (var pg = new PostgreSQLContainer("postgres:19")) {
            pg.start();
            var source = new DriverManagerDataSource(pg.getJdbcUrl(),pg.getUsername(),pg.getPassword());
            var config = Flyway.configure().schemas("core").dataSource(source);
            config.target("1").load().migrate();
            var db = new JdbcTemplate(source);
            UUID legacy=UUID.randomUUID(), id=UUID.randomUUID();
            db.update("INSERT INTO core.conversations(id,channel,blob_key) VALUES (?,'upload','old')",legacy);
            Flyway.configure().schemas("core").dataSource(source).load().migrate();
            var tx = new TransactionTemplate(new DataSourceTransactionManager(source));
            var channels = mock(FamilyChannels.class);
            when(channels.enabled("family")).thenReturn(java.util.List.of("telegram"));
            var service = new Interventions(db,channels);
            var worker = new AlertDispatcher(db,tx,channels,service);
            assertThrows(ResponseStatusException.class,()->service.owned(legacy,"citizen"));
            db.update("INSERT INTO core.conversations(id,channel,blob_key,owner_name) VALUES (?,'upload','new','citizen')",id);
            assertThrows(ResponseStatusException.class,()->service.owned(id,"citizen2"));
            assertEquals("pending",service.check("citizen",id,"new@demo",false).decision());
            tx.executeWithoutResult(t -> {
                for(String f : java.util.List.of("family","family2","family3")) service.invite("citizen",f);
                assertThrows(ResponseStatusException.class,()->service.invite("citizen","family4"));
                service.observe(id,31,"payment_ask",InterventionPolicy.Reason.payment_after_isolation);
            });
            assertEquals(0,service.alerts("family").size());
            UUID contact=service.contacts("family").getFirst().id();
            tx.executeWithoutResult(t -> {
                assertThrows(ResponseStatusException.class,()->service.consent("citizen",contact,true));
                service.consent("family",contact,true);
                service.request("citizen",id);
                service.request("citizen",id);
            });
            assertEquals(1,service.alerts("family").size());
            var alert=service.alerts("family").getFirst();
            assertTrue(alert.summary().contains("31/100"));
            assertThrows(ResponseStatusException.class,()->service.acknowledge("family2",alert.id()));
            tx.executeWithoutResult(t -> service.acknowledge("family",alert.id()));
            assertTrue(service.alerts("family").getFirst().acknowledged());
            assertEquals("allow",service.check("citizen",id,"known@demo",false).decision());
            var pause=tx.execute(t -> service.check("citizen",id,"new@demo",true));
            assertEquals("pause",pause.decision());
            assertEquals(pause.cooldownUntil(),service.check("citizen",id,"new@demo",true).cooldownUntil());
            db.update("UPDATE core.incidents SET cooldown_until=now()-interval '1 second' WHERE conversation_id=?",id);
            assertEquals("allow",service.check("citizen",id,"new@demo",false).decision());

            doThrow(new java.io.IOException("offline")).doNothing().when(channels).deliver(eq("telegram"),eq("family"),anyString());
            worker.dispatch();
            assertEquals("queued",db.queryForObject("SELECT state FROM core.alert_deliveries",String.class));
            db.update("UPDATE core.alert_deliveries SET next_attempt=now()");
            worker.dispatch();
            worker.dispatch();
            verify(channels,times(2)).deliver(eq("telegram"),eq("family"),anyString());
            assertEquals("sent",db.queryForObject("SELECT state FROM core.alert_deliveries",String.class));
            tx.executeWithoutResult(t -> service.consent("family",contact,false));
            assertTrue(service.alerts("family").isEmpty());
            tx.executeWithoutResult(t -> {
                service.invite("citizen","family");
                UUID newContact=service.contacts("family").getFirst().id();
                service.consent("family",newContact,true);
                assertTrue(service.alerts("family").isEmpty());
                service.request("citizen",id);
                service.consent("citizen",newContact,false);
            });
            worker.dispatch();
            assertEquals(1,db.queryForObject("SELECT count(*) FROM core.alert_deliveries WHERE state='cancelled'",Integer.class));
            verify(channels,times(2)).deliver(eq("telegram"),eq("family"),anyString());
            assertThrows(ResponseStatusException.class,()->service.acknowledge("family",alert.id()));
        }
    }
}
