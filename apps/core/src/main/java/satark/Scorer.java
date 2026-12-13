package satark;

import java.util.ArrayList;
import java.util.List;

/** Scores each prefix. Each ordered milestone earns its bonus once. */
public record Scorer(int isolationBonus, int paymentBonus, int cap) {
    public record Evidence(String stage, int delta) {}
    public List<Integer> scores(List<Evidence> evidence) {
        var scores = new ArrayList<Integer>();
        boolean authority = false, isolation = false, payment = false;
        int score = 0;
        for (var item : evidence) {
            if (item.delta < 0 || item.delta > 30) throw new IllegalArgumentException("Invalid risk delta");
            int delta = item.delta;
            switch (item.stage) {
                case "authority" -> authority = true;
                case "isolation" -> {
                    if (authority && !isolation) {
                        isolation = true;
                        delta += isolationBonus;
                    }
                }
                case "payment_ask" -> {
                    if (isolation && !payment) {
                        payment = true;
                        delta += paymentBonus;
                    }
                }
                case "contact", "fear_or_reward" -> { }
                default -> throw new IllegalArgumentException("Unknown stage");
            }
            score = Math.min(cap, score + delta);
            scores.add(score);
        }
        return scores;
    }
}
