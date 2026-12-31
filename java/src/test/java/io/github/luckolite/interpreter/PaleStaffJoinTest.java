// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.Arrays;
import org.junit.Test;
import static org.junit.Assert.*;

public class PaleStaffJoinTest {
    private static final int WIDTH = 600, HEIGHT = 244;

    private static byte[][] page(boolean first, boolean second) {
        var labels = new byte[WIDTH * HEIGHT];
        var prepared = new byte[labels.length];
        Arrays.fill(prepared, (byte) 255);
        for (int top : new int[]{40, 152}) {
            for (int k = 0; k < 5; k++)
                for (int x = 52; x <= 548; x++) {
                    int p = (top + k * 8) * WIDTH + x;
                    labels[p] = 4;
                    prepared[p] = (byte) (top == 40 ? 145 : 198);
                }
            for (int x : new int[]{52, 197, 379, 548})
                for (int y = top; y <= top + 32; y++) {
                    labels[y * WIDTH + x] = 1;
                    prepared[y * WIDTH + x] = 105;
                }
        }
        for (int y = 73; y < 152; y++) {
            if (first) prepared[y * WIDTH + 197] = 105;
            if (second) prepared[y * WIDTH + 379] = (byte) 212;
        }
        return new byte[][]{labels, prepared, prepared.clone()};
    }

    private static int count(byte[][] page) {
        return OmrMeasurePostProcessor.detectSystems(page[0], page[1], page[2], WIDTH, HEIGHT, null).systems().size();
    }

    @Test public void aFadedSecondBarNeedsInkAcrossBothRasters() {
        assertEquals(2, count(page(false, false)));
        assertEquals(2, count(page(true, false)));
        assertEquals(2, count(page(false, true)));
        for (int plane : new int[]{1, 2}) {
            var broken = page(true, true);
            for (int y = 96; y < 120; y++) broken[plane][y * WIDTH + 379] = (byte) 255;
            assertEquals(2, count(broken));
        }
        assertEquals(1, count(page(true, true)));
    }
}
