// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import static org.junit.Assert.*;
import java.util.*;
import org.junit.Test;

public class BareFifthTest {
    static final int W = 216, H = 244, X = 111, Y = 101, G = 16, Z = Y + 2 * G;
    final byte[] ink = new byte[W * H];

    void rect(byte[] plane, int x, int y, int w, int h) {
        for (int j = y; j < y + h; j++) Arrays.fill(plane, j * W + x, j * W + x + w, (byte) 12);
    }

    public BareFifthTest() {
        Arrays.fill(ink, (byte) 255);
        for (int y : new int[]{Y, Z})
            for (int j = -6; j <= 6; j++) {
                int dx = (int) Math.round(9 * Math.sqrt(1 - j * j / 49.0));
                rect(ink, X - dx, y + j, dx * 2 + 1, 1);
            }
        rect(ink, X - 9, Y, 3, 2 * G + 28);
    }

    Object mark(int y) throws Exception {
        var type = Class.forName(OmrScoreInterpreter.class.getName() + "$Component");
        var make = type.getDeclaredConstructors()[0];
        make.setAccessible(true);
        return make.newInstance(178, X - 9, X + 9, y - 6, y + 6, (float) X, (float) y);
    }

    boolean bare(byte[] raw, boolean third) throws Exception {
        Object a = mark(Y), b = mark(Z);
        var heads = third ? List.of(a, b, mark(Y + G)) : List.of(a, b);
        var test = OmrScoreInterpreter.class.getDeclaredMethod("bareFifth",
                byte[].class, byte[].class, int.class, int.class, a.getClass(), List.class, float.class);
        test.setAccessible(true);
        boolean top = (boolean) test.invoke(null, ink, raw, W, H, a, heads, (float) G);
        assertEquals(top, test.invoke(null, ink, raw, W, H, b, heads, (float) G));
        return top;
    }

    @Test public void sharedShaftWithShortExposedTip() throws Exception {
        assertTrue(bare(ink.clone(), false));
        assertFalse(bare(null, false));
        assertFalse(bare(ink.clone(), true));
    }
    @Test public void flagOnEitherExposureSurvives() throws Exception {
        byte[] raw = ink.clone();
        rect(raw, X - 9, Z + 21, 16, 5);
        assertFalse(bare(raw, false));
        rect(ink, X - 9, Z + 21, 16, 5);
        assertFalse(bare(raw, false));
    }
    @Test public void beamToLeftSurvives() throws Exception {
        rect(ink, X - 80, Z + 21, 74, 7);
        assertFalse(bare(ink.clone(), false));
    }
    @Test public void opposingVoiceSurvives() throws Exception {
        rect(ink, X + 7, Y - 52, 3, 53);
        rect(ink, X + 7, Y - 52, 48, 7);
        assertFalse(bare(ink.clone(), false));
    }
    @Test public void brokenConnectorCannotProveOneChord() throws Exception {
        Arrays.fill(ink, W * (Y + 13), W * (Y + 18), (byte) 255);
        assertFalse(bare(ink.clone(), false));
    }
}
