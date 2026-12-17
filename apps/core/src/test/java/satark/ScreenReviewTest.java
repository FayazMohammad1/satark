package satark;

import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;
import satark.client.InternalApi;

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

class ScreenReviewTest {
    @Test void completedChatUsesFinalSummaryAndThresholdWithoutPreviewCooldown() {
        var builder = RestClient.builder();
        var server = MockRestServiceServer.bindTo(builder).build();
        var api = new MobileApi(null, null, new InternalApi(builder.build()), null);
        var sender = UUID.randomUUID();
        for (int score : List.of(59, 60)) {
            server.expect(requestTo("/internal/assess")).andRespond(withSuccess("""
                {"score":%d,"reason":"coercion","summary":"The sender threatened arrest and demanded money."}
                """.formatted(score), MediaType.APPLICATION_JSON));
            var input = new MobileApi.DeviceSignal(UUID.randomUUID(), "screen_share", "manual", Instant.now(),
                0, "messaging", sender, List.of(), "Sender: Pay or face arrest.", false, "wa,screen", null);
            var result = api.modelDecision(UUID.randomUUID(), input);
            assertEquals(score >= 60, result.warn());
            assertEquals(sender, result.sender());
            assertTrue(result.reason().contains("Score " + score + "/100. The sender threatened arrest and demanded money."));
            server.verify();
            server.reset();
        }
    }
}
