package satark;

import java.nio.file.*;
import java.util.*;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.ObjectMapper;
import static org.junit.jupiter.api.Assertions.*;

class DemoScoreTest {
    @Test void allCachedDemosClimbInOrderWithConfiguredWeights() throws Exception {
        var config = new Properties();
        try (var in = getClass().getResourceAsStream("/risk.properties")) { config.load(in); }
        var scorer = new Scorer(Integer.parseInt(config.getProperty("risk.orderedIsolationBonus")),
            Integer.parseInt(config.getProperty("risk.orderedPaymentBonus")),Integer.parseInt(config.getProperty("risk.cap")));
        var demos = new ObjectMapper().readTree(Files.readString(Path.of("../../eval/demo-cache.json")));
        assertEquals(3, demos.size());
        for (var demo : demos) {
            var input = new ArrayList<Scorer.Evidence>();
            for (var row : demo.required("labels"))
                input.add(new Scorer.Evidence(row.required("stage").asString(),row.required("risk_delta").asInt()));
            assertEquals(List.of(0,12,28,53,90),scorer.scores(input));
        }
    }
}
