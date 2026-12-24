// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.Arrays;
import org.junit.Test;
import static org.junit.Assert.*;

public class HairpinTieGuardTest {
    private static final int W = 280, H = 160;

    private static byte[] wedge(int horizontal, int vertical) {
        var ink = new byte[W * H];
        Arrays.fill(ink, (byte) 255);
        for (int d = 0; d <= 160; d++) {
            int x = horizontal > 0 ? 85 + d : 195 - d;
            for (int sign : new int[]{-1, 1}) {
                int y = 80 + vertical * 27 + sign * Math.round(.05f * d);
                ink[y * W + x] = 0;
                ink[(y - 1) * W + x] = ink[(y + 1) * W + x] = 0;
            }
        }
        return ink;
    }

    private static boolean only(byte[] a, byte[] b) {
        return HairpinTieGuard.onlyHairpin(a, b, W, H, 60, 220, 80, 20);
    }

    @Test public void openingAndClosingForksAboveAndBelow() {
        for (int horizontal : new int[]{-1, 1})
            for (int vertical : new int[]{-1, 1}) {
                var a = wedge(horizontal, vertical);
                assertTrue(only(a, a.clone()));
            }
    }

    @Test public void anotherArcInEitherRasterKeepsTheTie() {
        var a = wedge(1, -1);
        var b = a.clone();
        for (int i = 0; i < 160; i++) {
            int y = 80 + Math.round(i * (160 - i) / 400f);
            b[y * W + 60 + i] = 0;
        }
        assertFalse(only(a, b));
        assertFalse(only(b, a));
        assertFalse(only(a, wedge(-1, -1)));
        assertFalse(only(a, wedge(1, 1)));
    }

    @Test public void forkMustExtendPastHeadAndHaveBothRasters() {
        var a = wedge(1, -1);
        assertFalse(only(a, null));
        assertFalse(only(a, new byte[15]));
        assertFalse(HairpinTieGuard.onlyHairpin(a, a, W, H, 60, 220, 24, 20));
        for (int y = 0; y < H; y++) Arrays.fill(a, y * W + 221, y * W + 246, (byte) 255);
        assertFalse(only(a, a));
    }
}
