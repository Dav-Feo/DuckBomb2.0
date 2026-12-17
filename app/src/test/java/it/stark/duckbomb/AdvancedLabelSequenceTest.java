package it.stark.duckbomb;

import org.junit.Test;
import java.util.HashSet;
import java.util.Set;
import static org.junit.Assert.*;

public class AdvancedLabelSequenceTest {
    @Test public void rotatesAtExactActiveTimeBoundary() {
        assertEquals(0, AdvancedLabelSequence.slot(180000, 180000));
        assertEquals(0, AdvancedLabelSequence.slot(180000, 135001));
        assertEquals(1, AdvancedLabelSequence.slot(180000, 135000));
        assertEquals(2, AdvancedLabelSequence.slot(180000, 90000));
    }
    @Test public void countdownSharesTheRotationBoundary() {
        assertEquals(45000L, AdvancedLabelSequence.untilNextSlotMs(180000, 180000));
        assertEquals(16000L, AdvancedLabelSequence.untilNextSlotMs(180000, 151000));
        assertEquals(15000L, AdvancedLabelSequence.untilNextSlotMs(180000, 150000));
        assertEquals(5000L, AdvancedLabelSequence.untilNextSlotMs(180000, 140000));
        assertEquals(1L, AdvancedLabelSequence.untilNextSlotMs(180000, 135001));
        assertEquals(45000L, AdvancedLabelSequence.untilNextSlotMs(180000, 135000));
        assertEquals(44000L, AdvancedLabelSequence.untilNextSlotMs(180000, 134000));
        assertEquals(45000L, AdvancedLabelSequence.untilNextSlotMs(180000, 90000));
    }
    @Test public void restoredSequenceMatchesAndNeverReusesLabelDuringGame() {
        AdvancedLabelSequence sequence = new AdvancedLabelSequence("123456789");
        AdvancedLabelSequence restored = new AdvancedLabelSequence("123456789");
        Set<String> used = new HashSet<>();
        for (int slot = 0; slot < 240; slot++) {
            String label = sequence.labelAt(slot);
            assertTrue(PublicLabelCheck.valid(label));
            assertTrue(used.add(label));
            assertEquals(label, restored.labelAt(slot));
            if (slot > 0) assertFalse(PublicLabelCheck.matches(label, sequence.labelAt(slot - 1)));
        }
    }
}
