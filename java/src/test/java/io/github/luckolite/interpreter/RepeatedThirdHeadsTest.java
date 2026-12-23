// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import static org.junit.Assert.*;
import java.util.Arrays;
import java.util.List;
import org.junit.Test;

public class RepeatedThirdHeadsTest {
    private static final int WIDTH = 960, HEIGHT = 400;
    private static final List<PlayingTechniqueDetector.Staff> STAFFS = List.of(
            new PlayingTechniqueDetector.Staff(70, 150, 20, 0, 2),
            new PlayingTechniqueDetector.Staff(240, 320, 20, 1, 2));

    private static ScoreNoteEvent head(float x, int step) {
        return new ScoreNoteEvent(0, x, step, 0, 2, (150 - step * 10f) / HEIGHT, false,
                0, 1, ScoreNoteEvent.ACCIDENTAL_FROM_KEY, 0).withStemDirection(-1);
    }

    private static void oval(byte[] ink, int x, int y) {
        for (int dy = -10; dy <= 10; dy++) for (int dx = -13; dx <= 13; dx++)
            if (dx * dx * 100 + dy * dy * 169 <= 16900) ink[(y + dy) * WIDTH + x + dx] = 0;
    }

    private static byte[] raster(boolean pair) {
        var ink = new byte[WIDTH * HEIGHT];
        Arrays.fill(ink, (byte) 255);
        for (int x : new int[]{240, 480, 720}) {
            if (x == 240 && !pair) oval(ink, x, 110);
            else {
                oval(ink, x, 100);
                oval(ink, x, 120);
            }
        }
        return ink;
    }

    private static ScorePageInterpretation page() {
        return new ScorePageInterpretation(List.of(new MeasureRegion(0, 1, .1f, .9f)),
                List.of(head(.25f, 4), head(.5f, 4), head(.75f, 3), head(.75f, 5)));
    }

    @Test public void twoFusedHeadsMatchAClearThirdOnTheSameStaff() {
        var score = page();
        var fixed = RepeatedThirdHeads.apply(score, raster(true), WIDTH, HEIGHT, STAFFS);
        assertEquals(List.of(3, 5, 3, 5, 3, 5), fixed.notes().stream().map(ScoreNoteEvent::staffStep).toList());
        assertEquals(head(.25f, 3), fixed.notes().get(0));
        assertEquals(head(.25f, 5), fixed.notes().get(1));
        assertSame(fixed, RepeatedThirdHeads.apply(fixed, raster(true), WIDTH, HEIGHT, STAFFS));
    }

    @Test public void anIsolatedMatchOrUnrelatedVoiceDoesNotSplit() {
        var score = page();
        assertSame(score, RepeatedThirdHeads.apply(score, raster(false), WIDTH, HEIGHT, STAFFS));
        var other = new ScorePageInterpretation(score.measures(),
                List.of(head(.25f, 4), head(.5f, 4), head(.75f, 3), head(.75f, 5).withStemDirection(1)));
        assertSame(other, RepeatedThirdHeads.apply(other, raster(true), WIDTH, HEIGHT, STAFFS));
    }
}
