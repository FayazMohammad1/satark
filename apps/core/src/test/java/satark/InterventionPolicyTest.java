package satark;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static satark.InterventionPolicy.Reason.*;

class InterventionPolicyTest {
    final InterventionPolicy policy = new InterventionPolicy(60, 75);

    @Test void thresholdsAreExclusive() {
        var turns = policy.new History();
        assertEquals(none, turns.advance("contact", 60));
        assertEquals(warning, turns.advance("authority", 61));
        assertEquals(warning, turns.advance("contact", 75));
        assertEquals(high_risk, turns.advance("contact", 76));
    }

    @Test void onlyPaymentAfterIsolationOverridesScoreAndPersists() {
        var turns = policy.new History();
        assertEquals(none, turns.advance("payment_ask", 10));
        assertEquals(none, turns.advance("isolation", 20));
        assertEquals(none, turns.advance("contact", 20));
        assertEquals(payment_after_isolation, turns.advance("payment_ask", 30));
        assertEquals(payment_after_isolation, turns.advance("contact", 30));
        assertEquals(none, policy.new History().advance("payment_ask", 30));
    }
}
