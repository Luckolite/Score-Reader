// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.Arrays;
import org.junit.Test;
import static org.junit.Assert.*;

public class PairedDotTieTest {
    private static byte[] dots(int gap, int mode) {
        var page = new byte[120 * 80];
        Arrays.fill(page, (byte) 255);
        for (int y : new int[]{40 - gap, 40}) {
            if (mode == 1 && y == 40) continue;
            for (int j = -1; j <= 1; j++)
                Arrays.fill(page, (y + j) * 120 + 29 + 2 * gap, (y + j) * 120 + 32 + 2 * gap, (byte) 15);
        }
        if (mode == 2) {
            for (int x = 30 + gap; x < 30 + 4 * gap; x++)
                page[(40 + (int) Math.round(.78 * gap * Math.sin(Math.PI * (x - 30 - gap) / (3 * gap)))) * 120 + x] = 50;
        }
        return page;
    }

    @Test public void aConnectedArcInEitherExposurePreservesTheTie() {
        for (int gap : new int[]{6, 7, 8, 9, 10}) {
            var original = dots(gap, 0);
            for (int mode = 0; mode < 3; mode++) {
                var scan = dots(gap, mode);
                assertEquals(mode == 0, ShadedCompactTieRidge.separatedPair(
                        original, scan, 120, 80, 30, 40, 30 + 4 * gap, 3, gap));
                assertEquals(mode == 0, ShadedCompactTieRidge.separatedPair(
                        scan, original, 120, 80, 30, 40, 30 + 4 * gap, 3, gap));
            }
        }
    }
}
