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
        return step(prepared, raw, offset, halfWidth, 330);
    }

    private static int step(byte[] prepared, byte[] raw, int offset, int halfWidth, int area) throws Exception {
        var type = Class.forName(OmrScoreInterpreter.class.getName() + "$Component");
        var ctor = type.getDeclaredConstructors()[0];
        ctor.setAccessible(true);
        var mask = ctor.newInstance(area, X + offset - halfWidth, X + offset + halfWidth,
                Y - 9, Y + 9, (float) (X + offset), (float) Y);
        var method = LedgerShaftOwnership.class.getDeclaredMethod("distantOpenHead",
                byte[].class, byte[].class, int.class, int.class, type, OmrScoreInterpreter.Staff.class);
        method.setAccessible(true);
        var staff = new OmrScoreInterpreter.Staff(Y + 3 * G, Y + 7 * G, G);
        return (int) method.invoke(null, prepared, raw, W, W, mask, staff);
    }

    @Test public void coveredWholeNeedsCrownArcAndBothShortLedgers() throws Exception {
        var ink = head(true, 230);
        for (int y = -10; y <= 7; y++)
            Arrays.fill(ink, (Y+y)*W + X-11, (Y+y)*W + X+12, (byte) 35);
        bar(ink, Y, 21);
        var filled = ink.clone();
        for (int y = -10; y <= -6; y++)
            Arrays.fill(ink, (Y+y)*W + X-5, (Y+y)*W + X, (byte) 230);
        var noArc = ink.clone();
        for (int dx = 26; dx <= 68; dx++)
            for (int dy = 0; dy < 3; dy++) {
                int at = (Y - (dx-26)/4 + dy)*W + X + dx;
                ink[at] = filled[at] = 35;
            }
        assertEquals(14, step(ink, ink.clone(), 0, G, 470));
        assertEquals(0, step(ink, noArc, 0, G, 470));
        assertEquals(0, step(filled, ink, 0, G, 470));
        var noLedger = ink.clone();
        Arrays.fill(noLedger, (Y+2*G-2)*W, (Y+2*G+3)*W, (byte) 230);
        assertEquals(0, step(ink, noLedger, 0, G, 470));
        var stem = ink.clone();
        for (int y = Y; y < Y + 3*G; y++) stem[y*W + X-13] = 35;
        assertEquals(0, step(stem, ink, 0, G, 470));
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

    private static byte[] firstLedger(int paper, int lines) {
        int height = 204;
        byte[] ink = Arrays.copyOf(head(false, paper), W * height);
        Arrays.fill(ink, (Y + G) * W, ink.length, (byte) paper);
        for (int line = 0; line < lines; line++) bar(ink, Y + G + G / 2 + line * G, X - 1);
        return ink;
    }

    private static boolean firstSpace(byte[] prepared, byte[] raw) throws Exception {
        var type = Class.forName(OmrScoreInterpreter.class.getName() + "$Component");
        var ctor = type.getDeclaredConstructors()[0];
        ctor.setAccessible(true);
        var mask = ctor.newInstance(330, X - G, X + G, Y - 9, Y + 9, (float) X, (float) Y);
        var method = LedgerShaftOwnership.class.getDeclaredMethod("firstSpaceWhole",
                byte[].class, byte[].class, int.class, int.class, type, OmrScoreInterpreter.Staff.class);
        method.setAccessible(true);
        var staff = new OmrScoreInterpreter.Staff(Y + 26, Y + 26 + 4 * G, G);
        return (boolean) method.invoke(null, prepared, raw, W, prepared.length / W, mask, staff);
    }

    @Test public void adjacentSpaceNeedsBothStaffsAndSeparateLedgerInk() throws Exception {
        var ink = firstLedger(250, 5);
        var raw = firstLedger(185, 5);
        org.junit.Assert.assertTrue(firstSpace(ink, raw));
        org.junit.Assert.assertFalse(firstSpace(ink, ink));
        org.junit.Assert.assertFalse(firstSpace(ink, firstLedger(185, 3)));
        var crossed = raw.clone();
        bar(crossed, Y, G);
        org.junit.Assert.assertFalse(firstSpace(ink, crossed));
        var attached = raw.clone();
        for (int y = Y; y <= Y + G * 3; y++) attached[y * W + X + G - 2] = 35;
        org.junit.Assert.assertFalse(firstSpace(ink, attached));
        var empty = raw.clone();
        Arrays.fill(empty, (Y + 8) * W, (Y + 15) * W, (byte) 185);
        org.junit.Assert.assertFalse(firstSpace(ink, empty));
    }
}
