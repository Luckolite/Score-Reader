// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import org.junit.Test;

import static org.junit.Assert.assertEquals;

public class MixedMaskLowerThirdTest {
    private static final int WIDTH = 180, HEIGHT = 250, X = 90, Y = 112, GAP = 18;

    @Test
    public void shadedLowerThirdSharesACompleteShaft() throws Exception {
        byte[] ink = page();
        assertEquals(1, recover(ink, ink.clone(), false, true));
    }

    @Test
    public void aLabeledLowerMemberIsNeverAddedTwice() throws Exception {
        byte[] ink = page();
        assertEquals(0, recover(ink, ink.clone(), true, true));
    }

    @Test
    public void isolatedSymbolWithoutASecondLabelIsNotAChord() throws Exception {
        byte[] ink = page();
        assertEquals(0, recover(ink, ink.clone(), false, false));
    }

    @Test
    public void bothSourceAndPreparedHeadsAndShaftAreRequired() throws Exception {
        byte[] ink = page();
        byte[] hollow = ink.clone();
        for (int y = Y - 4; y <= Y + 4; y++)
            Arrays.fill(hollow, y * WIDTH + X - 4, y * WIDTH + X + 5, (byte) 255);
        assertEquals(0, recover(ink, hollow, false, true));
        assertEquals(0, recover(hollow, ink, false, true));
        byte[] cut = ink.clone();
        Arrays.fill(cut, 0, WIDTH * (Y - 28), (byte) 255);
        assertEquals(0, recover(ink, cut, false, true));
    }

    @Test
    public void octaveNeedsAnUnbrokenSharedStemAndNoFlagInEitherPlane() throws Exception {
        int high = 90, low = high + GAP * 7 / 2;
        byte[] gray = new byte[WIDTH * HEIGHT], labels = new byte[gray.length];
        Arrays.fill(gray, (byte) 255);
        for (int y = high - 39; y < low; y++) {
            Arrays.fill(gray, y * WIDTH + X + 8, y * WIDTH + X + 11, (byte) 0);
            Arrays.fill(labels, y * WIDTH + X + 8, y * WIDTH + X + 11, OmrMeasurePostProcessor.STEM_OR_REST);
        }
        var type = Class.forName(OmrScoreInterpreter.class.getName() + "$Component");
        var ctor = type.getDeclaredConstructors()[0];
        ctor.setAccessible(true);
        var heads = new ArrayList<>();
        for (int cy : new int[] {high, low}) {
            for (int dy = -9; dy <= 9; dy++)
                for (int dx = -10; dx <= 10; dx++)
                    if (dx * dx / 100f + dy * dy / 81f <= 1f)
                        gray[(cy + dy) * WIDTH + X + dx] = 0;
            heads.add(ctor.newInstance(260, X - 10, X + 10, cy - 9, cy + 9, (float) X, (float) cy));
        }
        var test = OmrScoreInterpreter.class.getDeclaredMethod("bareClosingOctave", type, type,
                byte[].class, byte[].class, byte[].class, int.class, int.class, float.class);
        test.setAccessible(true);
        var raw = gray.clone();
        assertEquals(true, test.invoke(null, heads.get(0), heads.get(1), labels, gray, raw, WIDTH, HEIGHT, GAP));
        for (int y = high - 39; y < high - 32; y++)
            Arrays.fill(raw, y * WIDTH + X + 9, y * WIDTH + X + 27, (byte) 0);
        assertEquals(false, test.invoke(null, heads.get(0), heads.get(1), labels, gray, raw, WIDTH, HEIGHT, GAP));
        assertEquals(false, test.invoke(null, heads.get(0), heads.get(1), labels, raw, gray, WIDTH, HEIGHT, GAP));
        Arrays.fill(labels, (byte) 0);
        assertEquals(false, test.invoke(null, heads.get(0), heads.get(1), labels, gray, gray.clone(), WIDTH, HEIGHT, GAP));
    }

    private static byte[] page() {
        byte[] ink = new byte[WIDTH * HEIGHT];
        Arrays.fill(ink, (byte) 255);
        for (int cy : new int[] {Y - 19, Y})
            for (int dy = -9; dy <= 9; dy++)
                for (int dx = -10; dx <= 10; dx++)
                    if (dx * dx / 100f + dy * dy / 81f <= 1f)
                        ink[(cy + dy) * WIDTH + X + dx] = (byte) (cy == Y ? 100 : 0);
        for (int row = Y - 78; row < Y; row++)
            Arrays.fill(ink, row * WIDTH + X + 8, row * WIDTH + X + 11, (byte) 0);
        return ink;
    }

    private static int recover(byte[] ink, byte[] raw, boolean existing, boolean split) throws Exception {
        byte[] labels = new byte[ink.length];
        for (int y = Y - 9; y <= Y + 9; y++)
            for (int x = X - 10; x <= X + 10; x++)
                labels[y * WIDTH + x] = split && x < X
                        ? OmrMeasurePostProcessor.CLEF_OR_KEY : OmrMeasurePostProcessor.SYMBOL;
        var type = Class.forName(OmrScoreInterpreter.class.getName() + "$Component");
        var ctor = type.getDeclaredConstructors()[0];
        ctor.setAccessible(true);
        var heads = new ArrayList<>();
        heads.add(ctor.newInstance(260, X - 10, X + 10, Y - 28, Y - 10, (float) X, Y - 19f));
        if (existing) heads.add(ctor.newInstance(260, X - 10, X + 10, Y - 9, Y + 9, (float) X, (float) Y));
        var staff = new OmrScoreInterpreter.Staff(30, 102, GAP);
        staff.count = 2;
        var filled = new ArrayList<>();
        var method = OmrScoreInterpreter.class.getDeclaredMethod("recoverMixedMaskLowerThirds",
                byte[].class, byte[].class, byte[].class, int.class, int.class,
                List.class, List.class, List.class);
        method.setAccessible(true);
        method.invoke(null, labels, ink, raw, WIDTH, HEIGHT, List.of(staff), heads, filled);
        assertEquals((existing ? 2 : 1) + filled.size(), heads.size());
        return filled.size();
    }
}
