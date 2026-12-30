// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import static org.junit.Assert.assertEquals;
import java.util.Arrays;
import org.junit.Test;

/** Synthetic ledger masks with no neighboring staff to lend a reference line. */
public final class OpenLedgerHeadTest {
    private static final int W = 144, X = 72, Y = 48, G = 16;

    private static void bar(byte[] ink, int y, int radius) {
        for (int i = y - 1; i <= y + 1; i++)
            Arrays.fill(ink, i * W + X - radius, i * W + X + radius + 1, (byte) 35);
    }

    private static byte[] head(boolean crossed, int paper) {
        var ink = new byte[W * W];
        Arrays.fill(ink, (byte) paper);
        for (int y = -10; y <= 10; y++) {
            for (int x = -16; x <= 16; x++) {
                double offset = x - .2 * y;
                if (x * x / 256.0 + y * y / 100.0 <= 1
                        && offset * offset / 25 + y * y / 49.0 >= 1)
                    ink[(Y + y) * W + X + x] = 35;
            }
        }
        if (crossed) bar(ink, Y, G);
        int nearest = Y + (crossed ? G : 10);
        bar(ink, nearest, G);
        bar(ink, nearest + G, G);
        return ink;
    }

    private static int step(byte[] prepared, byte[] raw, int offset, int halfWidth) throws Exception {
        var type = Class.forName(OmrScoreInterpreter.class.getName() + "$Component");
        var ctor = type.getDeclaredConstructors()[0];
        ctor.setAccessible(true);
        var mask = ctor.newInstance(330, X + offset - halfWidth, X + offset + halfWidth,
                Y - 9, Y + 9, (float) (X + offset), (float) Y);
        var method = OmrScoreInterpreter.class.getDeclaredMethod("distantOpenHead",
                byte[].class, byte[].class, int.class, int.class, type, OmrScoreInterpreter.Staff.class);
        method.setAccessible(true);
        var staff = new OmrScoreInterpreter.Staff(Y + 3 * G, Y + 7 * G, G);
        return (int) method.invoke(null, prepared, raw, W, W, mask, staff);
    }

    @Test public void usesApertureToDistinguishSpaceAndLine() throws Exception {
        assertEquals(14, step(head(true, 252), head(true, 151), 0, G));
        assertEquals(13, step(head(false, 252), head(false, 151), 0, G));
        assertEquals(0, step(head(false, 252), head(true, 151), 0, G));
    }

    @Test public void clippedMaskMustHaveMatchingOffset() throws Exception {
        assertEquals(13, step(head(false, 252), head(false, 151), -5, 11));
        assertEquals(0, step(head(false, 252), head(true, 151), -5, 11));
    }

    @Test public void requiresTwoShortRulesAndHollowBody() throws Exception {
        var ink = head(true, 250);
        bar(ink, Y + 2 * G, 39);
        assertEquals(0, step(ink, ink.clone(), 0, G));
        ink = head(true, 250);
        Arrays.fill(ink, (Y + G - 2) * W, (Y + G + 3) * W, (byte) 250);
        assertEquals(0, step(ink, ink.clone(), 0, G));
        ink = head(true, 250);
        for (int y = Y - 7; y <= Y + 7; y++) bar(ink, y, 7);
        assertEquals(0, step(ink, ink.clone(), 0, G));
    }

    @Test public void refusesShaftOnEitherPlane() throws Exception {
        var ink = head(false, 245);
        for (int y = Y; y <= Y + 4 * G; y++)
            Arrays.fill(ink, y * W + X - 16, y * W + X - 13, (byte) 35);
        assertEquals(0, step(ink, head(false, 245), 0, G));
        assertEquals(0, step(head(false, 245), ink, 0, G));
    }
}
