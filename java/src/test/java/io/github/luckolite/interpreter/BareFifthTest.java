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

    private void sweep(boolean bent, boolean taper, boolean joined) {
        int column = X - 8;
        rect(ink, X - 9, Z + 27, 3, 7);
        for (int dx = -6 * G; dx <= 6 * G; dx++) {
            float distance = dx / (float) G;
            int rise = bent ? Math.round(.025f * distance * distance * G) : 0;
            int half = taper && dx >= 4 * G ? 2 : 4;
            rect(ink, column + dx, Z + 33 + rise - half, 1, 2 * half + 1);
        }
        if (joined) rect(ink, column + 6 * G - 2, Z - 8, 3, 57);
    }

    @Test public void uninterruptedTaperedArcTouchesStem() throws Exception {
        sweep(true, true, false);
        assertTrue(bare(ink.clone(), false));
        var second = ink.clone();
        rect(second, X - 8 + 5 * G, Z, 3, 44);
        assertFalse(bare(second, false));
    }

    @Test public void straightBeamWithNarrowEndRemains() throws Exception {
        sweep(false, true, false);
        assertFalse(bare(ink.clone(), false));
    }

    @Test public void curvedStrokeJoiningAnotherStemRemains() throws Exception {
        sweep(true, true, true);
        assertFalse(bare(ink.clone(), false));
    }

    @Test public void uniformCurvedBeamRemains() throws Exception {
        sweep(true, false, false);
        assertFalse(bare(ink.clone(), false));
    }
    private boolean shortThird(byte[] raw) throws Exception {
        Object a = mark(Y + G), b = mark(Z);
        var test = OmrScoreInterpreter.class.getDeclaredMethod("sharedDownstem",
                byte[].class, byte[].class, int.class, int.class, a.getClass(), List.class,
                float.class, boolean.class);
        test.setAccessible(true);
        return (boolean) test.invoke(null, ink, raw, W, H, a, List.of(a, b), (float) G, true);
    }

    @Test public void shortThirdRequiresBothBareExposures() throws Exception {
        Arrays.fill(ink, 0, (Y + G) * W, (byte) 255);
        rect(ink, X - 9, Y + G - 5, 18, 11);
        assertTrue(shortThird(ink.clone()));
        var raw = ink.clone();
        rect(raw, X - 9, Z + 20, 45, 8);
        assertFalse(shortThird(raw));
    }

    @Test public void lowQuarterRequiresTwoDistinctTurns() {
        Arrays.fill(ink, (byte) 255);
        int bottom = 180;
        for (int y = 0; y <= 4 * G; y += G) rect(ink, 0, bottom - y, W, 2);
        for (int y = 0; y < G; y++) {
            rect(ink, X + 3 - y / 2, bottom - G * 2 + y, 5 + y / 2, 1);
            rect(ink, X - y / 2, bottom - G + y, 5 + y / 2, 1);
        }
        assertTrue(OmrScoreInterpreter.lowQuarterShape(ink, W, H, X, bottom, G));
        var blank = ink.clone();
        rect(blank, X + 2, bottom - G, 3, 2 * G);
        assertFalse(OmrScoreInterpreter.lowQuarterShape(blank, W, H, X, bottom, G));
        rect(ink, X - 6, bottom - G * 2, 13, 2 * G);
        assertFalse(OmrScoreInterpreter.lowQuarterShape(ink, W, H, X, bottom, G));
    }

    @Test public void unsupportedLowerVoiceNeedsBothTurnsAndClearMargins() {
        Arrays.fill(ink, (byte) 255);
        int bottom = 180;
        for (int y = 0; y <= 4 * G; y += G) rect(ink, 0, bottom - y, W, 2);
        for (int y = 0; y < G; y++)
            rect(ink, X + 2 - y / 2, bottom - G * 2 + y, 5 + y / 2, 1);
        assertFalse(OmrScoreInterpreter.lowerVoiceTurn(ink, W, H, X, bottom, G));
        for (int y = 0; y < G; y++)
            rect(ink, X - y / 2, bottom - G + y, 7 + y / 2, 1);
        assertTrue(OmrScoreInterpreter.lowerVoiceTurn(ink, W, H, X, bottom, G));
        var stemmed = ink.clone();
        rect(stemmed, X + 5, bottom - G * 2, 2, G * 3);
        assertFalse(OmrScoreInterpreter.lowerVoiceTurn(stemmed, W, H, X, bottom, G));
        for (int y = 0; y < G; y++)
            System.arraycopy(ink, (bottom - G + y) * W, ink, (bottom - 2 * G + y) * W, W);
        assertFalse(OmrScoreInterpreter.lowerVoiceTurn(ink, W, H, X, bottom, G));
    }
}
