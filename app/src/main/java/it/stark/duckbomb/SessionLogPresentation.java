package it.stark.duckbomb;

/** Read-only projection for the digital puzzle history screen. */
final class SessionLogPresentation {
    final String outcome;
    final boolean hasResult, completed;
    final long playedMs;
    final int pauses;

    private SessionLogPresentation(String outcome, boolean hasResult, boolean completed,
                                   long playedMs, int pauses) {
        this.outcome = outcome;
        this.hasResult = hasResult;
        this.completed = completed;
        this.playedMs = playedMs;
        this.pauses = pauses;
    }

    static SessionLogPresentation from(String mode, String outcome, String verification,
            boolean finalized, boolean completed, long plannedMs, long playedMs, int pauses,
            long verificationPlayedMs, int verificationPauses) {
        // A recorded puzzle result takes precedence only in the history view.
        if ("STANDARD".equals(mode) && ("MATCH".equals(verification) || "MISMATCH".equals(verification))) {
            return new SessionLogPresentation("MATCH".equals(verification) ? "SUCCESS" : "INCORRECT",
                    true, true, Math.max(0L, Math.min(plannedMs, verificationPlayedMs)),
                    Math.max(0, verificationPauses));
        }
        return new SessionLogPresentation(outcome, finalized, completed, playedMs, pauses);
    }
}
