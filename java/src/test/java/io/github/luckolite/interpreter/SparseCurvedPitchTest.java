// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.Arrays;
import org.junit.Test;
import static org.junit.Assert.*;

public class SparseCurvedPitchTest {
    private static final int W = 360, H = 280;
    private static byte[] plane(int floor, float slope, int rules) {
        byte[] pixels = new byte[W * H];
        Arrays.fill(pixels, (byte)245);
        for (int x = 0; x < W; x++) {
            for (int row = 0; row < rules; row++) {
                int y = floor - 12 * row + Math.round(slope * (x - 180));
                pixels[y * W + x] = 12;
                pixels[(y + 1) * W + x] = 12;
            }
        }
        return pixels;
    }

    private static float[] fit(byte[] a, byte[] b, float prior) {
        return StaffLocalRules.sparseCurvedPitch(a, b, W, H, 180, 150, 174, 186, prior, 11.3f);
    }

    @Test public void recoverBothSlopes() {
        for (float slope : new float[]{-.13f, .13f}) {
            byte[] a = plane(180, slope, 5);
            var result = fit(a, a.clone(), 157);
            assertNotNull(result);
            assertEquals(5, Math.round((result[0] - 150) * 2 / result[1]));
        }
    }

    @Test public void rejectConflictingRasters() {
        assertNull(fit(plane(180, .13f, 5), plane(168, .13f, 5), 157));
    }

    @Test public void rejectMissingOrAliasedSupport() {
        byte[] a = plane(180, -.13f, 5);
        assertNull(fit(a, a, 157));
        assertNull(fit(a, plane(180, -.13f, 4), 157));
        assertNull(fit(a, new byte[W * H], 157));
    }

    @Test public void leaveFlatOrAlreadyCorrectNotesAlone() {
        byte[] a = plane(180, 0, 5);
        assertNull(fit(a, a.clone(), 157));
        byte[] b = plane(180, .13f, 5);
        assertNull(fit(b, b.clone(), 180));
    }

    @Test public void bracketFirstLedgerFromTwoSides() {
        var a = plane(144, .05f, 5);
        var fit = StaffLocalRules.bracketLedger(a, a.clone(), W, H, 180, 156, 140, 12, .05f);
        assertNotNull(fit);
        assertEquals(144, fit.bottom(), 1);
        assertEquals(12, fit.gap(), .6f);
    }

    @Test public void noLedgerFrameWhenPlanesOrSidesDisagree() {
        var a = plane(144, .05f, 5);
        assertNull(StaffLocalRules.bracketLedger(a, a, W, H, 180, 156, 140, 12, .05f));
        assertNull(StaffLocalRules.bracketLedger(a, plane(132, .05f, 5), W, H, 180, 156, 140, 12, .05f));
        assertNull(StaffLocalRules.bracketLedger(a, a.clone(), W, H, 180, 168, 140, 12, .05f));
        for (int y = 0; y < H; y++) Arrays.fill(a, y * W, y * W + 179, (byte)245);
        assertNull(StaffLocalRules.bracketLedger(a, a.clone(), W, H, 180, 156, 140, 12, .05f));
    }
}
