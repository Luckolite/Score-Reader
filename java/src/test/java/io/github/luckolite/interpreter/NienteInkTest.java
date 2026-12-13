// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.Arrays;
import org.junit.Test;
import static org.junit.Assert.*;

public final class NienteInkTest {
    @Test public void bindsOnlyTheHollowCircleAtTheAttachedTip() {
        int width = 96, height = 64, x = 48, y = 32;
        var ink = new byte[width * height];
        Arrays.fill(ink, (byte) 255);
        for (int dy = -5; dy <= 5; dy++) {
            for (int dx = -5; dx <= 5; dx++) {
                int radiusSquared = dx * dx + dy * dy;
                if (radiusSquared >= 16 && radiusSquared <= 25)
                    ink[(y + dy) * width + x + dx] = 0;
            }
        }
        assertFalse(NienteInk.inBand(ink, width, height, x, y - 3, y + 3, 12, -1));

        for (int step = 0; step <= 24; step++) {
            int rise = Math.round(step * .15f);
            ink[(y - rise) * width + x - 5 - step] = 0;
            ink[(y + rise) * width + x - 5 - step] = 0;
        }
        assertTrue(NienteInk.inBand(ink, width, height, x, y - 3, y + 3, 12, -1));
        assertFalse(NienteInk.inBand(ink, width, height, x, y - 3, y + 3, 12, 1));

        ink[y * width + x + 4] = (byte) 255;
        ink[y * width + x + 5] = (byte) 255;
        assertFalse(NienteInk.inBand(ink, width, height, x, y - 3, y + 3, 12, -1));
    }
}
