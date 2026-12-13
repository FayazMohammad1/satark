package satark;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.assertEquals;

class IntakeTest {
    @Test void retainsExportTimestampAndScrubsMixedScriptDigits() {
        assertEquals("[1/2/26, 10:45] You: code [redacted]",
            Intake.scrub("[1/2/26, 10:45] You: code １ २-3 4"));
    }
    @Test void scrubIsIdempotent() {
        String once=Intake.scrub("Code 1-2-3-4");
        assertEquals(once, Intake.scrub(once));
    }
}
