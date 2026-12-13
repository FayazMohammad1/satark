package satark;

import java.util.List;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

/** Internal co-occurrence lookup using the labels already stored by Conversation Shield. */
interface GraphRepository {
    List<String> relatedEntities(String value);
}

@Repository
class PostgresGraphRepository implements GraphRepository {
    private final JdbcTemplate db;
    PostgresGraphRepository(JdbcTemplate db) { this.db = db; }
    public List<String> relatedEntities(String value) {
        return db.queryForList("""
            WITH observations AS (
                SELECT DISTINCT conversation_id, e->>'value' AS value
                FROM core.messages
                CROSS JOIN LATERAL jsonb_array_elements(label_json::jsonb->'entities') AS e
            )
            SELECT DISTINCT other.value FROM observations target JOIN observations other
            USING (conversation_id) WHERE target.value=? AND other.value<>target.value ORDER BY other.value
            """, String.class, value);
    }
}
