// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import static org.junit.Assert.*;
import java.util.Arrays;
import org.junit.Test;

public class ShaftThroughRulesTest {
    private static final int W = 100, H = 90, X = 46, G = 16;

    private static byte[] ink(int separation, int thickness) {
        byte[] a = new byte[W * H];
        Arrays.fill(a, (byte) 242);
        for (int y = 20; y <= 56; y++) {
            int dy = y - 29;
            boolean rule = dy >= 0 && dy < thickness || dy >= separation && dy < separation + thickness;
            Arrays.fill(a, y * W + X - 1, y * W + X + (rule ? 36 : 1), (byte) 22);
        }
        return a;
    }

    private static boolean shaft(byte[] a) {
        return OmrScoreInterpreter.shaftThroughRules(a, W, H, X, 20, 56, G);
    }

    @Test public void continuousAxisWithOnlyTwoExteriorStaffRules() {
        assertTrue(shaft(ink(G, 3)));
        assertTrue(shaft(ink(G + 1, 4)));
        assertFalse(OmrScoreInterpreter.shaftThroughRules(ink(G, 3), W, H, W - 1, 20, 56, G));
    }

    @Test public void preservesSeparateRootsAndGenuineExteriorInk() {
        byte[] split = ink(G, 3);
        Arrays.fill(split, 37 * W + X - 1, 37 * W + X + 1, (byte) 242);
        assertFalse(shaft(split));
        assertFalse(shaft(ink(G, 7)));
        assertFalse(shaft(ink(G - 5, 4)));
        byte[] hook = ink(G, 3);
        for (int y = 30; y <= 46; y++) hook[y * W + X + 10] = 18;
        assertFalse(shaft(hook));
    }
}
