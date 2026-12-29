// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.Arrays;
import org.junit.Test;
import static org.junit.Assert.*;

public class ConfirmedCurvedPitchTest {
    private static final int WIDTH = 380, HEIGHT = 380, HEAD_X = 154;
    private static final int BOTTOM = 220, GAP = 16;

    @Test
    public void bothRasterPlanesMustSupportFiveRulesOnBothSides() {
        byte[] source = staff(0, false);
        byte[] prepared = staff(0, false);
        var phase = fit(prepared, source, BOTTOM - GAP);
        assertNotNull(phase);
        assertEquals(BOTTOM, phase[0], 1);
        assertEquals(GAP, phase[1], .4f);
        assertNull(fit(staff(GAP, false), source, BOTTOM - GAP));
        assertNull(fit(prepared, staff(0, true), BOTTOM - GAP));
    }

    private static float[] fit(byte[] prepared, byte[] source, float y) {
        return StaffLocalRules.confirmedCurvedPhase(prepared, source, WIDTH, HEIGHT,
                HEAD_X, y, HEAD_X - 7, HEAD_X + 7, BOTTOM + 14, GAP);
    }

    private static byte[] staff(int shift, boolean missingRightRail) {
        byte[] gray = new byte[WIDTH * HEIGHT];
        Arrays.fill(gray, (byte) 225);
        for (int rail = 0; rail < 5; rail++)
            for (int x = 48; x <= 272; x++) {
                if (Math.abs(x - HEAD_X) <= 9 || missingRightRail && rail == 3 && x > HEAD_X) continue;
                int y = BOTTOM + shift - rail * GAP + Math.round((x - HEAD_X) * .104f);
                gray[y * WIDTH + x] = 48;
            }
        return gray;
    }
}
