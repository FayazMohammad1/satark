package satark;

import java.util.*;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.server.ResponseStatusException;
import tools.jackson.databind.ObjectMapper;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class TelegramTest {
    final TelegramGateway gateway = mock(TelegramGateway.class);
    final JdbcTemplate db = mock(JdbcTemplate.class);
    final Conversations conversations = mock(Conversations.class);
    final ObjectMapper json = new ObjectMapper();
    final Telegram telegram = new Telegram(gateway,"test-secret","https://satark.invalid",conversations,db);

    @Test void missingSecretClosesIntake() {
        when(gateway.configured()).thenReturn(true);
        var rejected = assertThrows(ResponseStatusException.class, () -> telegram.receive("",json.createObjectNode()));
        assertEquals(403,rejected.getStatusCode().value());
        verifyNoInteractions(db,conversations);
    }
    @Test void retriedUpdateKeepsItsConversationAndReplyReceipt() {
        when(gateway.configured()).thenReturn(true);
        when(db.queryForMap("SELECT conversation_id,replied FROM core.telegram_updates WHERE update_id=?",1L))
            .thenReturn(Map.of("replied",true));
        var update = json.readTree("{\"update_id\":1,\"message\":{\"chat\":{\"id\":2},\"text\":\"hello\"}}");
        assertEquals(Map.of("status","ok"),telegram.receive("test-secret",update));
        verifyNoInteractions(conversations);
        verify(gateway,never()).reply(anyLong(),anyString());
    }
}
