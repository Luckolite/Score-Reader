// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.Arrays;
import java.util.List;
import org.junit.Test;
import static org.junit.Assert.*;

/** Synthetic slur over an interior rule, including page tilt and a reduced stemmed attack. */
public final class InteriorRuleSlurTest {
    private static final int W = 224, H = 192, X = 112, Y = 96;

    private static byte[] ink(int direction, int paper, boolean stem, boolean filled) {
        byte[] gray = new byte[W * H];
        Arrays.fill(gray, (byte) paper);
        for (int x = 8; x < W - 8; x++) {
            int dx = x - X, axis = Y - Math.round(dx * .1f);
            for (int step = -2; step <= 2; step++)
                for (int y = -1; y <= 1; y++) gray[(axis + 16 * step + y) * W + x] = 18;
            if (direction != 0) {
                int bow = axis + direction * Math.round(2 + dx * .22f - dx * dx * .001f);
                for (int y = -2; y <= 2; y++) gray[(bow + y) * W + x] = 18;
            }
            if (filled && Math.abs(dx) <= 9)
                for (int y = -8; y <= 8; y++)
                    if (dx * dx + y * y <= 76) gray[(Y + y) * W + x] = 18;
        }
        if (stem)
            for (int y = Y - 51; y <= Y; y++) Arrays.fill(gray, y * W + X + 4, y * W + X + 6, (byte) 18);
        return gray;
    }

    private static boolean rejected(byte[] gray, byte[] raw) throws Exception {
        var c = Class.forName(OmrScoreInterpreter.class.getName() + "$Component");
        var make = c.getDeclaredConstructors()[0];
        make.setAccessible(true);
        var head = make.newInstance(72, X - 4, X + 4, Y - 5, Y + 5, (float) X, (float) Y);
        var s = Class.forName(OmrScoreInterpreter.class.getName() + "$Staff");
        var staff = s.getDeclaredConstructor(float.class, float.class, float.class);
        staff.setAccessible(true);
        var method = OmrScoreInterpreter.class.getDeclaredMethod("ownedByCurvedStroke",
                byte[].class, byte[].class, int.class, int.class, c, s, List.class);
        method.setAccessible(true);
        return (boolean) method.invoke(null, gray, raw, W, H, head, staff.newInstance(64f, 128f, 16f), List.of(head));
    }

    @Test public void bothTiltsKeepTheDiagonalSeparateFromTheRule() throws Exception {
        for (int sign : new int[]{-1, 1})
            assertTrue(rejected(ink(sign, 245, false, false), ink(sign, 162, false, false)));
    }

    @Test public void requireBothSourcesToAgreeOnTheCrossing() throws Exception {
        byte[] printed = ink(1, 245, false, false);
        assertFalse(rejected(printed, ink(-1, 162, false, false)));
        assertFalse(rejected(printed, ink(0, 162, false, false)));
        assertFalse(rejected(printed, printed));
    }

    @Test public void anIndependentStemOrFullBodyProtectsTheHead() throws Exception {
        assertFalse(rejected(ink(1, 245, true, false), ink(1, 162, true, false)));
        assertFalse(rejected(ink(1, 245, false, true), ink(1, 162, false, true)));
    }
}
