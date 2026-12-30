// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.Arrays;
import org.junit.Test;
import static org.junit.Assert.*;

public class SlopingRepeatRuleTest {
    private static final int W = 200, H = 200, G = 16;

    private byte[] render(int sign, boolean thin, int dots, boolean tilt) {
        byte[] source = new byte[W * H];
        Arrays.fill(source, (byte) 238);
        for (int y = 68; y <= 132; y++) {
            int x = 100 + (tilt ? Math.round((y - 100) * -.11f) : 0);
            for (int d = -5; d <= 5; d++) source[y * W + x + d] = 33;
            if (thin) for (int d = 14; d <= 16; d++) source[y * W + x + sign * d] = 33;
            for (int j = 0; j < dots; j++) {
                int cy = 92 + j * G;
                int cx = 100 + sign * 30 + (tilt ? Math.round((cy - 100) * -.11f) : 0);
                for (int col = cx - 4; col <= cx + 4; col++)
                    if (Math.hypot(y - cy, col - cx) <= 4) source[y * W + col] = 33;
            }
        }
        return source;
    }

    @Test public void readsBothDirectionsOnASlope() {
        for (int sign : new int[]{-1, 1}) {
            byte[] ink = render(sign, true, 2, true);
            assertTrue(RepeatBarlineNoteAliases.slopingRule(ink, ink.clone(), W, H, G, 100, 106, 88, 96));
            assertTrue(RepeatBarlineNoteAliases.slopingRule(ink, ink.clone(), W, H, G, 98, 104, 104, 112));
        }
    }

    @Test public void requiresTwoDotsAndSeparatedRulesInBothViews() {
        byte[] ink = render(-1, true, 2, false);
        for (byte[] other : new byte[][]{render(-1, false, 2, false), render(-1, true, 1, false),
                render(1, true, 2, false)}) {
            assertFalse(RepeatBarlineNoteAliases.slopingRule(ink, other, W, H, G, 99, 105, 88, 96));
        }
        assertFalse(RepeatBarlineNoteAliases.slopingRule(ink, ink.clone(), W, H, G, 90, 110, 88, 96));
        assertFalse(RepeatBarlineNoteAliases.slopingRule(ink, ink.clone(), W, H, G, 1, 4, 88, 96));
    }
}
