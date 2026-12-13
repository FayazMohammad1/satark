package satark;

/** Evaluate committed turns in order, starting with a fresh history per conversation snapshot. */
record InterventionPolicy(int warningAbove, int highRiskAbove) {
    enum Reason { none, warning, high_risk, payment_after_isolation }

    class History {
        private boolean isolated;
        private boolean paymentAfterIsolation;

        Reason advance(String stage, int score) {
            if ("isolation".equals(stage)) isolated = true;
            if (isolated && "payment_ask".equals(stage)) paymentAfterIsolation = true;
            if (paymentAfterIsolation) return Reason.payment_after_isolation;
            if (score > highRiskAbove) return Reason.high_risk;
            if (score > warningAbove) return Reason.warning;
            return Reason.none;
        }
    }
}
