package it.stark.duckbomb;

import java.security.SecureRandom;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Random;
import java.util.Set;

/** Deterministic sequence of public labels for the local digital game. */
final class AdvancedLabelSequence {
    static final long INTERVAL_MS = 45_000L;
    private static final String ALPHABET = "ABCDEFGHIJKLMNOPQRSTUVWXYZ0123456789";
    private final Random random;
    private final List<String> labels = new ArrayList<>();
    private final Set<String> used = new HashSet<>();

    static String newSeed() {
        return Long.toString(new SecureRandom().nextLong());
    }

    static boolean validSeed(String seed) {
        try { Long.parseLong(seed); return true; }
        catch (NumberFormatException e) { return false; }
    }

    AdvancedLabelSequence(String seed) {
        random = new Random(Long.parseLong(seed));
    }

    static int slot(long totalMs, long remainingMs) {
        return (int)(elapsedActiveMs(totalMs, remainingMs) / INTERVAL_MS);
    }

    private static long elapsedActiveMs(long totalMs, long remainingMs) {
        return Math.max(0L, Math.min(totalMs, totalMs - remainingMs));
    }

    // Display-only countdown, derived from the same clock as slot().
    static long untilNextSlotMs(long totalMs, long remainingMs) {
        return INTERVAL_MS - elapsedActiveMs(totalMs, remainingMs) % INTERVAL_MS;
    }

    String labelAt(int slot) {
        if (slot < 0 || slot > 240) throw new IllegalArgumentException("Invalid game interval");
        while (labels.size() <= slot) {
            StringBuilder label = new StringBuilder(6);
            for (int i = 0; i < 6; i++) label.append(ALPHABET.charAt(random.nextInt(ALPHABET.length())));
            String candidate = label.toString();
            if (used.add(candidate)) labels.add(candidate);
        }
        return labels.get(slot);
    }
}
