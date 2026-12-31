// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.Arrays;
import org.junit.Test;
import static org.junit.Assert.*;

public class TripletReleaseTest {
    @Test public void terminalSilenceNeedsAnIsolatedBulbAndNarrowingTail() {
        byte[] ink = new byte[120 * 100];
        Arrays.fill(ink, (byte) 255);
        for (int y = 38; y <= 62; y++) {
            int x = y < 50 ? 74 : 78;
            Arrays.fill(ink, 120 * y + x, 120 * y + 89 - (y - 38) / 5, (byte) 30);
        }
        assertTrue(RepeatedBeamedTriplets.closingRest(ink, 120, 100, 10, 118, 50, 20));
        var bar = new MeasureRegion(0, 118f / 120, .05f, .95f);
        var rest = RepeatedBeamedTriplets.releaseRest(ink, 120, 100, 10, bar, 1, 20);
        assertNotNull(rest);
        assertEquals(1, rest.measureIndex());
        assertEquals(1.0 / 3, rest.durationBeats(), 0);
        assertEquals(81f / 118, rest.positionInMeasure(), .02);
        byte[] broken = ink.clone();
        Arrays.fill(broken, 120 * 55, 120 * 56, (byte) 255);
        assertFalse(RepeatedBeamedTriplets.closingRest(broken, 120, 100, 10, 118, 50, 20));
        Arrays.fill(ink, 120 * 61, 120 * 62, (byte) 255);
        assertFalse(RepeatedBeamedTriplets.closingRest(ink, 120, 100, 10, 118, 50, 20));
    }
}
