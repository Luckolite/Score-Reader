// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.Arrays;
import org.junit.Test;
import static org.junit.Assert.assertEquals;

public class ExpandedThirdStepTest {
    private static int read(int step, String fault) {
        int w = 130, h = 236, x = 65, y = 110, side = step < 0 ? -1 : 1;
        int distance = step < 0 ? 63 : 54;
        float bottom = step < 0 ? y - distance : y + distance + 64;
        byte[] a = new byte[w * h];
        Arrays.fill(a, (byte) 255);
        for (int dy = -7; dy <= 7; dy++) {
            for (int dx = -10; dx <= 10; dx++) {
                if (dy * dy / 49.0 + dx * dx / 100.0 < 1) a[w * (y + dy) + x + dx] = 0;
            }
        }
        for (int i = 1; i <= 3; i++) {
            int center = y + side * (distance - i * 18);
            int reach = fault.equals("long") ? 30 : 17;
            for (int row = center - 1; row <= center + 1; row++)
                Arrays.fill(a, row * w + x - reach, row * w + x + reach + 1, (byte) 156);
        }
        var b = a.clone();
        if (fault.equals("missing")) {
            int mid = y + side * (distance - 36);
            Arrays.fill(b, w * (mid - 2), w * (mid + 3), (byte) 255);
        }
        if (fault.equals("fourth")) Arrays.fill(b, w * y + x - 17, w * y + x + 18, (byte) 10);
        return LedgerSpaceRails.expandedThirdStep(a, b, w, h, x, y, bottom, 16, step);
    }

    @Test public void readsThirdLineAboveAndSpaceBelow() {
        assertEquals(14, read(15, ""));
        assertEquals(-7, read(-8, ""));
    }

    @Test public void requiresAllShortRailsAndAnOpenSpaceOnBothImages() {
        for (int step : new int[]{-8, 15}) {
            assertEquals(step, read(step, "missing"));
            assertEquals(step, read(step, "long"));
        }
        assertEquals(-8, read(-8, "fourth"));
    }
}
