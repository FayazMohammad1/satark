package satark;

import java.util.*;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class ScorerTest {
    final Scorer scorer = new Scorer(7,12,100);
    List<Integer> run(String... stages) {
        return scorer.scores(Arrays.stream(stages).map(s -> new Scorer.Evidence(s,10)).toList());
    }
    @Test void empty() { assertEquals(List.of(), run()); }
    @Test void orderedAcrossInterveningTurns() {
        assertEquals(List.of(10,20,37,59), run("authority","contact","isolation","payment_ask"));
    }
    @Test void outOfOrderEarnsNoBonus() {
        assertEquals(List.of(10,20,30),run("payment_ask","isolation","authority"));
    }
    @Test void eachBonusOnce() {
        assertEquals(List.of(10,27,37,59,69),run("authority","isolation","isolation","payment_ask","payment_ask"));
    }
    @Test void clamps() {
        assertEquals(100,scorer.scores(Collections.nCopies(10,new Scorer.Evidence("contact",30))).getLast());
    }
    @Test void rejectsInvalidEvidence() {
        for(int delta : List.of(-1,31)) assertThrows(IllegalArgumentException.class,
            () -> scorer.scores(List.of(new Scorer.Evidence("contact",delta))));
        assertThrows(IllegalArgumentException.class, () -> run("unknown"));
    }
    @Test void zeroEvidenceIsNeutral() {
        assertEquals(List.of(0),scorer.scores(List.of(new Scorer.Evidence("contact",0))));
    }
}
