// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.util.Arrays;
import org.junit.Test;

public class DetachedLowerChordTieTest {
    private static final int WIDTH = 124;
    private static final int HEIGHT = 110;
    private static final int LEFT = 37;
    private static final int RIGHT = 80;
    private static final float CENTER = 35f;
    private static final float GAP = 20f;

    @Test
    public void acceptsACompletePaleBowBelowTheBottomRule() {
        assertTrue(proved(raster(true, true)));
    }

    @Test
    public void rejectsStraightInkAndUnanchoredBow() {
        assertFalse(proved(raster(false, true)));
        assertFalse(proved(raster(true, false)));
    }

    @Test
    public void eachShoulderAndTheCenterMustBePresent() {
        for (int left : new int[] { LEFT, 55, RIGHT - 4 }) {
            byte[] gray = raster(true, true);
            for (int y = 60; y < 77; y++)
                Arrays.fill(gray, y * WIDTH + left, y * WIDTH + left + 5, (byte) 226);
            assertFalse(proved(gray));
        }
    }

    private static byte[] raster(boolean bow, boolean rule) {
        byte[] gray = new byte[WIDTH * HEIGHT];
        Arrays.fill(gray, (byte) 226);
        for (int x = LEFT; x <= RIGHT; x++) {
            if (rule) gray[54 * WIDTH + x] = (byte) 159;
            int y = 62;
            if (bow) y += Math.round(5 * (float) Math.sin(Math.PI * (x - LEFT) / (RIGHT - LEFT)));
            gray[y * WIDTH + x] = (byte) 177;
            gray[(y + 1) * WIDTH + x] = (byte) 186;
        }
        return gray;
    }

    private static boolean proved(byte[] gray) {
        return ShadedCompactTieRidge.detachedBelowBottomRule(gray, WIDTH, HEIGHT, LEFT, RIGHT, CENTER, GAP);
    }

    @Test
    public void detachedFirstSpaceTieNeedsAHollowChordAndBothRasters() throws Exception {
        byte[] ink = raster(true, true);
        assertTrue(firstSpace(ink, ink.clone(), true, 1));
        assertFalse(firstSpace(ink, raster(false, true), true, 1));
        assertFalse(firstSpace(raster(true, false), ink, true, 1));
        assertFalse(firstSpace(ink, ink.clone(), false, 1));
        assertFalse(firstSpace(ink, ink.clone(), true, 2));
        byte[] filled = ink.clone();
        for (int y = 36; y <= 54; y++)
            Arrays.fill(filled, y * WIDTH + 80, y * WIDTH + 104, (byte) 0);
        assertFalse(firstSpace(ink, filled, true, 1));
    }

    private static boolean firstSpace(byte[] gray, byte[] raw, boolean chord, int step) throws Exception {
        String name = OmrScoreInterpreter.class.getName();
        var component = Class.forName(name + "$Component");
        var head = component.getDeclaredConstructor(int.class, int.class, int.class, int.class, int.class,
                float.class, float.class);
        head.setAccessible(true);
        var detected = Class.forName(name + "$DetectedNote").getDeclaredConstructor(
                ScoreNoteEvent.class, component, float.class);
        detected.setAccessible(true);
        var first = new ScoreNoteEvent(0, .2f, 1, 0, 2, .4f, false, 0, 1,
                ScoreNoteEvent.ACCIDENTAL_FROM_KEY, 0);
        var end = new ScoreNoteEvent(0, .5f, step, 0, 2, .4f, false, 0, 0,
                ScoreNoteEvent.ACCIDENTAL_FROM_KEY, 2);
        var upper = new ScoreNoteEvent(0, .5f, 4, 0, 2, .2f, false, 0, 0,
                ScoreNoteEvent.ACCIDENTAL_FROM_KEY, 2);
        var notes = new java.util.ArrayList<>();
        notes.add(detected.newInstance(first, head.newInstance(300, 20, 40, 35, 55, 30f, 45f), GAP));
        if (chord) notes.add(detected.newInstance(upper, head.newInstance(300, 80, 103, 5, 25, 91f, 15f), GAP));
        notes.add(detected.newInstance(end, head.newInstance(300, 80, 103, 35, 55, 92f, 45f), GAP));
        var prove = TieContinuationAnalysis.class.getDeclaredMethod("detachedFirstSpaceChordTie",
                byte[].class, byte[].class, byte[].class, int.class, int.class,
                java.util.List.class, int.class, int.class);
        prove.setAccessible(true);
        return (boolean) prove.invoke(null, new byte[gray.length], gray, raw, WIDTH, HEIGHT,
                notes, 0, notes.size() - 1);
    }
}
