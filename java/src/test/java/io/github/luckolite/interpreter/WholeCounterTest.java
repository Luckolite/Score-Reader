// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import java.util.Arrays;
import org.junit.Test;

public final class WholeCounterTest {
    private static SeededWholeHeadRecovery.Head seed(int radius, float tilt) {
        var gray = new byte[80 * 80];
        Arrays.fill(gray, (byte) 255);
        for (int y = 30; y <= 50; y++) {
            int row = y * 80;
            Arrays.fill(gray, row + 24, row + 57, (byte) 0);
            if (Math.abs(y - 40) <= 7) {
                int center = row + 40 + Math.round(tilt * (y - 40));
                Arrays.fill(gray, center - radius, center + radius + 1, (byte) 255);
            }
        }
        return SeededWholeHeadRecovery.recover(gray, 80, 80, 18, 40, 40);
    }

    @Test public void rejectWideGapDespiteForwardTilt() {
        assertNotNull(seed(4, .25f));
        assertNull(seed(6, .55f));
    }
}
