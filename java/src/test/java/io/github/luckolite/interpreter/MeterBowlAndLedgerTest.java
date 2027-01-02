// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import static org.junit.Assert.*;
import org.junit.Test;
import java.util.Arrays;

public final class MeterBowlAndLedgerTest {
    private static byte[] blank() {
        var g = new byte[200 * 180];
        Arrays.fill(g, (byte) 255);
        return g;
    }

    @Test public void upperThirdNeedsBothLedgerWingsAndAStemInBothViews() {
        var g = blank();
        for (int y = 50; y <= 110; y += 20)
            Arrays.fill(g, y * 200 + 80, y * 200 + 121, (byte) 25);
        assertFalse(AccidentalPitchEvidence.ruledUpperThird(g, g.clone(), 200, 180, 100, 40, 20));
        for (int y = 18; y <= 60; y++) g[y * 200 + 111] = 25;
        assertTrue(AccidentalPitchEvidence.ruledUpperThird(g, g.clone(), 200, 180, 100, 40, 20));
        var partial = g.clone();
        Arrays.fill(partial, 50 * 200 + 80, 50 * 200 + 95, (byte) 255);
        assertFalse(AccidentalPitchEvidence.ruledUpperThird(g, partial, 200, 180, 100, 40, 20));
    }

    @Test public void commonTimeMustBeOpenAndPresentInBothViews() {
        var g = blank();
        for (int y = 48; y <= 112; y += 16)
            Arrays.fill(g, y * 200, (y + 1) * 200, (byte) 12);
        var bare = g.clone();
        for (int y = 56; y <= 104; y++)
            for (int x = 84; x <= 116; x++) {
                double dx = x - 100, dy = y - 80;
                if (dx * dx / 256 + dy * dy / 576 <= 1 && dx * dx / 100 + dy * dy / 400 >= 1
                        && (dx < 0 || Math.abs(dy) >= 9)) g[y * 200 + x] = 0;
            }
        assertTrue(AccidentalPitchEvidence.commonTimeBowl(g, g.clone(), 200, 180, 100, 72, 16));
        assertFalse(AccidentalPitchEvidence.commonTimeBowl(g, bare, 200, 180, 100, 72, 16));
    }
}
