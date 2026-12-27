// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.util.Arrays;
import org.junit.Test;

public final class ExtendedMeterCountersTest {
    private static final int WIDTH = 150;
    private static final int HEIGHT = 150;
    private static final int ANCHOR = 64;
    private static final int FIRST_LINE = 30;
    private static final int GAP = 16;

    @Test public void loweredDenominatorNeedsBothClosedCountersAndRightwardCrown() {
        byte[] page = new byte[WIDTH * HEIGHT];
        Arrays.fill(page, (byte) 255);
        ring(page, 1.42f, 1.22f, .30f, .28f);
        ring(page, 1f, 2.85f, .33f, .35f);
        ring(page, 1.12f, 4.49f, .43f, .43f);
        assertTrue(readsSixEight(page));

        byte[] open = page.clone();
        int opening = FIRST_LINE + Math.round(4.49f * GAP);
        Arrays.fill(open, opening * WIDTH + ANCHOR + Math.round(1.12f * GAP), (opening + 1) * WIDTH,
                (byte) 255);
        assertFalse(readsSixEight(open));

        Arrays.fill(page, 0, (FIRST_LINE + 2 * GAP) * WIDTH, (byte) 255);
        ring(page, 1.03f, 1.22f, .30f, .28f);
        assertFalse(readsSixEight(page));
    }

    private static boolean readsSixEight(byte[] page) {
        return ExtendedMeterCounters.sixEight(page, WIDTH, HEIGHT, ANCHOR, FIRST_LINE, GAP);
    }

    private static void ring(byte[] page, float x, float y, float rx, float ry) {
        float cx = ANCHOR + x * GAP, cy = FIRST_LINE + y * GAP;
        for (int row = Math.round(cy - GAP); row <= Math.round(cy + GAP); row++) {
            for (int col = Math.round(cx - GAP); col <= Math.round(cx + GAP); col++) {
                double dx = (col - cx) / (rx * GAP), dy = (row - cy) / (ry * GAP);
                double radius = dx * dx + dy * dy;
                if (radius >= 1 && radius <= 1.85) page[row * WIDTH + col] = 0;
            }
        }
    }
}
