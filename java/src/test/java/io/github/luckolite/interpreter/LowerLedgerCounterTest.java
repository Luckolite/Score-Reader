// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.Arrays;
import org.junit.Test;
import static org.junit.Assert.*;

public class LowerLedgerCounterTest {
    private static final int W = 160, H = 180, X = 80, Y = 80;

    private static byte[] image(int g, int omit) {
        var page = new byte[W * H];
        Arrays.fill(page, (byte) 255);
        for (int j = -g; j <= g; j++) {
            if (omit != 1) page[(Y - g) * W + X + j] = 0;
            page[Y * W + X + j] = 0;
        }
        for (int d = 1; d < .36f * g; d++) {
            int left = (Y - d) * W + X, right = (Y + d) * W + X;
            Arrays.fill(page, left - g / 2, left, (byte) 0);
            Arrays.fill(page, right, right + g / 2, (byte) 0);
            if (omit == 2) Arrays.fill(page, right - g / 2, right, (byte) 0);
        }
        if (omit != 3) {
            int rim = (Y + Math.round(.39f * g)) * W + X;
            Arrays.fill(page, rim - g / 2, rim + g / 4, (byte) 0);
        }
        if (omit != 4)
            for (int y = Y; y < Y + 3 * g; y++) page[y * W + X - Math.round(.6f * g)] = 0;
        return page;
    }

    @Test public void bothExposuresRequireRailsCounterRimAndShaft() {
        for (int g : new int[]{12, 15, 19, 24}) {
            byte[] labels = new byte[W * H];
            for (int y = Y; y < Y + 3 * g; y++)
                labels[y * W + X - Math.round(.6f * g)] = OmrMeasurePostProcessor.STEM_OR_REST;
            var full = image(g, 0);
            for (int omitted = 0; omitted <= 4; omitted++) {
                var other = image(g, omitted);
                assertEquals(omitted == 0, HollowChordRecovery.lowerLedgerCounter(labels, full, other, W, H, X, Y, g));
                assertEquals(omitted == 0, HollowChordRecovery.lowerLedgerCounter(labels, other, full, W, H, X, Y, g));
            }
            assertFalse(HollowChordRecovery.lowerLedgerCounter(labels, full, full.clone(), W, H, 1, Y, g));
            assertFalse(HollowChordRecovery.lowerLedgerCounter(new byte[W * H], full, full.clone(), W, H, X, Y, g));
        }
    }
}
