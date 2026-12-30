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
        assertEquals(BOTTOM, phase.bottom(), 1);
        assertEquals(GAP, phase.gap(), .4f);
        assertNull(fit(staff(GAP, false), source, BOTTOM - GAP));
        assertNull(fit(prepared, staff(0, true), BOTTOM - GAP));
    }

    @Test
    public void retainedFartherRailsCanVerifyAPartiallyOccludedStaff() {
        byte[] source = staff(0, false);
        byte[] prepared = staff(0, false);
        for (int x = HEAD_X + 10; x <= HEAD_X + 55; x++) {
            int y = BOTTOM - 3 * GAP + Math.round((x - HEAD_X) * .104f);
            source[y * WIDTH + x] = (byte) 225;
            prepared[y * WIDTH + x] = (byte) 225;
        }
        var phase = fit(prepared, source, BOTTOM - GAP);
        assertNotNull(phase);
        assertEquals(BOTTOM, phase.bottom(), 1);
        assertEquals(GAP, phase.gap(), .4f);
        assertNull(fit(prepared, staff(0, true), BOTTOM - GAP));
    }

    @Test
    public void aSlopingLedgerMustBeShortAndPresentOnBothSidesInBothPlanes() {
        byte[] ledger = ledger(HEAD_X - 13, HEAD_X + 13, -.156f);
        byte[] opposite = ledger(HEAD_X - 13, HEAD_X + 13, .156f);
        byte[] extended = ledger(HEAD_X - 32, HEAD_X + 32, -.156f);
        byte[] oneSide = ledger(HEAD_X - 13, HEAD_X - 7, -.156f);
        assertTrue(hasLedger(ledger, ledger.clone()));
        assertFalse(hasLedger(ledger, opposite));
        assertFalse(hasLedger(ledger, extended));
        assertFalse(hasLedger(ledger, oneSide));
    }

    private static boolean hasLedger(byte[] source, byte[] prepared) {
        return OmrScoreInterpreter.confirmedSlopedLedger(prepared, source, WIDTH, HEIGHT,
                HEAD_X, HEAD_X - 7, HEAD_X + 7, BOTTOM - 5 * GAP, GAP, -.156f);
    }

    private static byte[] ledger(int from, int through, float slope) {
        byte[] raster = new byte[WIDTH * HEIGHT];
        Arrays.fill(raster, (byte) 225);
        for (int x = from; x <= through; x++) {
            int y = BOTTOM - 5 * GAP + Math.round((x - HEAD_X) * slope);
            raster[y * WIDTH + x] = 48;
        }
        return raster;
    }

    @Test
    public void recenterOnlyAnUnambiguousDriftWithinTheSameStaff() {
        byte[] source = staff(0, false);
        var phase = recenter(source, GAP * 2);
        assertNotNull(phase);
        assertEquals(BOTTOM, phase.bottom(), 1);
        assertNotNull(recenter(source, -GAP));
        assertNull(recenter(source, GAP / 2));
        assertNull(recenter(source, 3 * GAP));
        assertNull(recenter(staff(0, true), GAP));
        assertNull(recenter(staff(GAP, false), GAP));
    }

    private static StaffLocalRules.CurvedPhase recenter(byte[] source, float drift) {
        return StaffLocalRules.displacedMeasurePhase(staff(0, false), source, WIDTH, HEIGHT,
                HEAD_X, BOTTOM - GAP, HEAD_X - 7, HEAD_X + 7, BOTTOM - 2 * GAP, GAP,
                BOTTOM + drift, GAP);
    }

    private static StaffLocalRules.CurvedPhase fit(byte[] prepared, byte[] source, float y) {
        return StaffLocalRules.confirmedCurvedPhase(prepared, source, WIDTH, HEIGHT,
                HEAD_X, y, HEAD_X - 7, HEAD_X + 7, BOTTOM + 14, GAP, .104f);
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
