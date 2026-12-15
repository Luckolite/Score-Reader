// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.Arrays;
import org.junit.Test;
import static org.junit.Assert.*;

public class BassInkAliasTest {
    private static final int W = 220, H = 220, X = 110, Y = 110;
    private final byte[] ink = new byte[W * H];

    public BassInkAliasTest() {
        Arrays.fill(ink, (byte) 248);
    }

    private void disc(int x, int y, int radius) {
        for (int dy = -radius; dy <= radius; dy++)
            for (int dx = -radius; dx <= radius; dx++)
                if (dx * dx + dy * dy <= radius * radius) ink[(y + dy) * W + x + dx] = 42;
    }

    @Test public void requireCompleteEightPetalRelease() {
        disc(X, Y, 5);
        for (int i = 0; i < 8; i++) {
            double angle = i * Math.PI / 4;
            for (int r = 4; r <= 15; r++)
                disc(X + (int) Math.round(r * Math.cos(angle)), Y + (int) Math.round(r * Math.sin(angle)),
                        r == 15 ? 4 : 1);
            if (i == 6) assertFalse(OmrScoreInterpreter.pedalPetalInk(ink, W, H, X - 10, Y + 10, 18));
        }
        assertTrue(OmrScoreInterpreter.pedalPetalInk(ink, W, H, X - 10, Y + 10, 18));
        assertFalse(OmrScoreInterpreter.pedalPetalInk(ink, W, H, X + 28, Y, 18));
    }

    @Test public void lowerRailNeedsAllThreeShafts() {
        for (int dx = -52; dx <= 9; dx++) {
            int y = Y - Math.round(dx * .43f);
            for (int dy = -6; dy <= 6; dy++) ink[(y + dy) * W + X + dx] = 42;
        }
        for (int dx : new int[]{-50, -20, 8}) {
            if (dx == 8) assertFalse(OmrScoreInterpreter.risingBassBeamInk(ink, W, H, X, Y, 20));
            int y = Y - Math.round(dx * .43f);
            for (int dy = 0; dy < 44; dy++) ink[(y - dy) * W + X + dx] = 42;
        }
        assertTrue(OmrScoreInterpreter.risingBassBeamInk(ink, W, H, X, Y, 20));
        disc(X, Y, 16);
        assertFalse(OmrScoreInterpreter.risingBassBeamInk(ink, W, H, X, Y, 20));
    }
}
