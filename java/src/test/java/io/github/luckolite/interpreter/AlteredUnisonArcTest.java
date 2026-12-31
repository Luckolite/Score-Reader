// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import static org.junit.Assert.*;
import java.util.Arrays;
import org.junit.Test;

public final class AlteredUnisonArcTest {
    private static byte[] plane(int side, int rise) {
        byte[] p = new byte[100 * 100];
        Arrays.fill(p, (byte) 255);
        for (int x = 24; x <= 60; x++) {
            float t = (x - 24) / 36f;
            int y = 50 + side * (12 + Math.round(4 * rise * t * (1 - t)));
            p[y * 100 + x] = 0;
        }
        for (int y = 22; y < 78; y++) p[y * 100 + 40] = 0;
        return p;
    }

    @Test public void crossedArmsSurviveInEitherDirection() {
        for (int side : new int[]{-1, 1}) {
            var pixels = plane(side, 7);
            assertNotNull(BeamedPairSlurs.alteredUnisonArc(pixels, pixels.clone(), 100, 100,
                    24, 50, 60, 50, 12, side, 0));
        }
    }

    @Test public void ruleOrOneSidedProcessingArtifactIsInsufficient() {
        var rule = plane(-1, 0);
        assertNull(BeamedPairSlurs.alteredUnisonArc(rule, rule.clone(), 100, 100,
                24, 50, 60, 50, 12, -1, 0));
        assertNull(BeamedPairSlurs.alteredUnisonArc(rule, plane(-1, 7), 100, 100,
                24, 50, 60, 50, 12, -1, 0));
    }
}
