// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.Arrays;
import org.junit.Test;
import static org.junit.Assert.*;

public class FlankingRulesTest {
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


    private static float[] fit(byte[] a, byte[] b) {
        return StaffLocalRules.flankPitch(a, b, W, H, 180, 132, 132, 10);
    }

    @Test public void interruptedChordRetainsBothSteps() {
        byte[] a = plane(168, -.156f, 5);
        for (int y : new int[]{114, 132}) {
            var phase = StaffLocalRules.flankPitch(a, a.clone(), W, H, 180, y, 132, 10);
            assertNotNull(phase);
            assertEquals((168 - y) / 6, Math.round(2 * (phase[0] - y) / phase[1]));
        }
    }

    @Test public void requireIndependentAgreement() {
        byte[] a = plane(168, -.156f, 5);
        assertNull(fit(a, a));
        assertNull(fit(a, plane(162, -.156f, 5)));
        assertNull(fit(a, plane(168, -.156f, 4)));
    }

    @Test public void rejectMissingMiddleAndOneSidedRules() {
        for (int radius : new int[]{18, 180}) {
            byte[] a = plane(168, -.156f, 5);
            for (int y = 0; y < H; y++)
                Arrays.fill(a, y * W + 162, y * W + 180 + radius, (byte)245);
            assertNull(fit(a, a.clone()));
        }
    }

    @Test public void rejectClippedAndInvalidFrames() {
        byte[] a = plane(168, -.156f, 5);
        assertNull(StaffLocalRules.flankPitch(a, a.clone(), W, H, 5, 132, 132, 10));
        assertNull(StaffLocalRules.flankPitch(a, a.clone(), W, H, 180, Float.NaN, 132, 10));
        assertNull(fit(a, new byte[1]));
    }
}
