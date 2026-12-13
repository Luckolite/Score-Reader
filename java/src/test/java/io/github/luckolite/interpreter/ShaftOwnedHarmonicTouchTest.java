// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.Arrays;
import java.util.List;
import org.junit.Test;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

/** Original raster drawings of a beamed fourth with a staff rule across the touch. */
public class ShaftOwnedHarmonicTouchTest {
    private static final int WIDTH = 240;
    private static final int HEIGHT = 240;
    private static final int GAP = 20;
    private static final int X = 100;
    private static final int STOPPED_Y = 160;
    private static final int DIAMOND_Y = 130;
    private static final int REPORTED_TOUCH_Y = 135;
    private static final int RADIUS = 9;

    @Test
    public void staffRuleAcrossHollowTouchDoesNotMakeASecondAttack() {
        byte[] ink = ruledTouch();
        var stopped = note(0, STOPPED_Y);
        var touch = note(3, REPORTED_TOUCH_Y);

        assertTrue(ArtificialHarmonics.filledQuarterCore(ink, WIDTH, HEIGHT, X, REPORTED_TOUCH_Y, GAP));
        assertEquals(List.of(stopped.withOctaveShift(2)), apply(ink, ink.clone(), GAP, stopped, touch));
    }

    @Test
    public void hollowOutlineMustAlsoExistOnTheOriginalRaster() {
        byte[] prepared = ruledTouch();
        byte[] original = prepared.clone();
        for (int y = DIAMOND_Y - RADIUS; y <= DIAMOND_Y + RADIUS; y++)
            for (int x = X - RADIUS; x <= X + RADIUS; x++)
                if (Math.abs(x - X) + Math.abs(y - DIAMOND_Y) <= RADIUS)
                    original[y * WIDTH + x] = 0;
        var stopped = note(0, STOPPED_Y);
        var upper = note(3, REPORTED_TOUCH_Y);

        assertEquals(List.of(stopped, upper), apply(prepared, original, GAP, stopped, upper));
    }

    @Test
    public void paperBetweenFilledHeadAndItsShaftDoesNotMakeAHarmonic() {
        int gap = 16;
        int upperY = STOPPED_Y - 3 * gap / 2;
        byte[] ink = new byte[WIDTH * HEIGHT];
        Arrays.fill(ink, (byte) 255);
        for (int y = -9; y <= 9; y++)
            for (int x = -11; x <= 11; x++) {
                float dx = x + y * .22f;
                if (dx * dx / 49f + y * y / 64f <= 1) ink[(upperY + y) * WIDTH + X + x] = 0;
            }
        for (int y = upperY - gap; y <= STOPPED_Y; y++)
            Arrays.fill(ink, y * WIDTH + X + 7, y * WIDTH + X + 9, (byte) 0);
        for (int y = upperY + 6; y < upperY + 9; y++)
            Arrays.fill(ink, y * WIDTH + X - 12, y * WIDTH + X + 11, (byte) 0);
        for (int y = upperY - gap / 2; y < upperY - gap / 2 + 2; y++)
            Arrays.fill(ink, y * WIDTH + 25, y * WIDTH + 175, (byte) 0);
        drawStoppedHead(ink);
        var stopped = note(0, STOPPED_Y);
        var upper = note(3, upperY);
        assertEquals(List.of(stopped, upper), apply(ink, ink.clone(), gap, stopped, upper));
    }

    private static byte[] ruledTouch() {
        byte[] ink = new byte[WIDTH * HEIGHT];
        Arrays.fill(ink, (byte) 255);
        for (int y = DIAMOND_Y - RADIUS; y <= DIAMOND_Y + RADIUS; y++)
            for (int x = X - RADIUS; x <= X + RADIUS; x++) {
                int distance = Math.abs(x - X) + Math.abs(y - DIAMOND_Y);
                if (distance >= 5 && distance <= RADIUS) ink[y * WIDTH + x] = 0;
            }
        for (int y = REPORTED_TOUCH_Y; y < REPORTED_TOUCH_Y + 3; y++)
            Arrays.fill(ink, y * WIDTH + 25, y * WIDTH + 175, (byte) 0);
        for (int y = DIAMOND_Y - GAP; y <= STOPPED_Y; y++)
            Arrays.fill(ink, y * WIDTH + X + 8, y * WIDTH + X + 11, (byte) 0);
        drawStoppedHead(ink);
        for (int y = STOPPED_Y - 4 * GAP; y <= STOPPED_Y; y += GAP)
            Arrays.fill(ink, y * WIDTH + 25, y * WIDTH + 175, (byte) 0);
        return ink;
    }

    private static void drawStoppedHead(byte[] ink) {
        for (int y = STOPPED_Y - 6; y <= STOPPED_Y + 6; y++)
            for (int x = X - 10; x <= X + 10; x++) {
                int dx = x - X, dy = y - STOPPED_Y;
                if (dx * dx / 100f + dy * dy / 36f <= 1) ink[y * WIDTH + x] = 0;
            }
    }

    private static ScoreNoteEvent note(int staffStep, int y) {
        return new ScoreNoteEvent(0, X / (float) WIDTH, staffStep, 0, 1, y / (float) HEIGHT, false, 0, 2,
                ScoreNoteEvent.ACCIDENTAL_FROM_KEY, 0, 0, 0, 0, ScoreNoteEvent.CLEF_TREBLE)
                .withBeamDotsAndStem(2, 0, 1);
    }

    private static List<ScoreNoteEvent> apply(
            byte[] ink, byte[] original, int gap, ScoreNoteEvent stopped, ScoreNoteEvent upper) {
        var measures = List.of(new MeasureRegion(0, 1, 0, 1));
        var staffs = List.of(new PlayingTechniqueDetector.Staff(STOPPED_Y - 4 * gap, STOPPED_Y, gap, 0, 1));
        return ArtificialHarmonics.apply(null, ink, original, WIDTH, HEIGHT, measures, List.of(stopped, upper), staffs);
    }
}
