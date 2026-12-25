package io.github.luckolite.interpreter;

import java.util.Arrays;
import org.junit.Test;
import static org.junit.Assert.*;

public class QuarterHookPairTest {
    @Test public void rejectCenteredHeadsAndTheWrongHandedHook() {
        byte[] a = new byte[240 * 160];
        Arrays.fill(a, (byte) 255);
        for (int y = 75; y <= 85; y++) Arrays.fill(a, y * 240 + 95, y * 240 + 106, (byte) 0);
        assertFalse(QuarterHookPair.lobe(a, 240, 160, 100, 80, 20, 1));
        for (int y = 77; y <= 82; y++) Arrays.fill(a, y * 240 + 102, y * 240 + 112, (byte) 0);
        assertTrue(QuarterHookPair.lobe(a, 240, 160, 100, 80, 20, 1));
        assertFalse(QuarterHookPair.lobe(a, 240, 160, 100, 80, 20, -1));
        for (int y = 77; y <= 82; y++) Arrays.fill(a, y * 240 + 89, y * 240 + 102, (byte) 0);
        assertFalse(QuarterHookPair.lobe(a, 240, 160, 100, 80, 20, 1));
    }

    @Test public void rejectOffPageOrMissingInk() {
        byte[] a = new byte[240 * 160];
        assertFalse(QuarterHookPair.lobe(a, 240, 160, 10, 80, 20, 1));
        assertFalse(QuarterHookPair.lobe(null, 240, 160, 10, 80, 20, 1));
        assertFalse(QuarterHookPair.lobe(a, 240, 160, 100, 80, 20, -1));
    }
}
