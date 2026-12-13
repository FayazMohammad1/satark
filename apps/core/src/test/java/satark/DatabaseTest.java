package satark;

import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;
import org.testcontainers.postgresql.PostgreSQLContainer;
import java.sql.DriverManager;
import static org.junit.jupiter.api.Assertions.*;

class DatabaseTest {
    @Test void migrationsAndUniqueness() throws Exception {
        try (var pg = new PostgreSQLContainer("postgres:19")) {
            pg.start();
            Flyway.configure().schemas("core").dataSource(pg.getJdbcUrl(),pg.getUsername(),pg.getPassword()).load().migrate();
            try (var conn = DriverManager.getConnection(pg.getJdbcUrl(),pg.getUsername(),pg.getPassword());
                 var stmt = conn.createStatement()) {
                stmt.execute("INSERT INTO core.conversations(id,channel,blob_key) VALUES ('00000000-0000-0000-0000-000000000001','upload','test')");
                String insert="INSERT INTO core.messages(conversation_id,ordinal,message_id,sender,text,ts) VALUES ('00000000-0000-0000-0000-000000000001',0,'m_1','user','hello','')";
                stmt.execute(insert);
                assertThrows(java.sql.SQLException.class, () -> stmt.execute(insert));
            }
        }
    }
}
