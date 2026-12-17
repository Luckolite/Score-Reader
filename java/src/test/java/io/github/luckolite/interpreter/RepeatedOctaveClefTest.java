// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import static org.junit.Assert.*;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import org.junit.Test;

public final class RepeatedOctaveClefTest {
    private static final int W = 720, H = 360;
    private static ScoreNoteEvent head(int x, int y, int staff, int step, int beams, int dir, int clef) {
        return new ScoreNoteEvent(0, x / (float) W, step, staff, 2, y / (float) H, false, 0,
                beams, 2, 0).withStemDirection(dir).withClef(clef);
    }

    @Test public void shiftedClefNeedsBothBeamsAndBothIndependentStems() {
        for (float rest : new float[] {.5f, .75f, .875f}) verifyRest(rest);
    }

    private static void verifyRest(float restBeats) {
        byte[] ink = new byte[W * H];
        Arrays.fill(ink, (byte) 240);
        var notes = new ArrayList<ScoreNoteEvent>();
        for (int k = 0; k < 2; k++) {
            int x = 165 + 340 * k, y = 197 - 50 * k;
            int clef = k == 0 ? 30 : 18;
            for (int step : new int[]{5, 8, 12})
                notes.add(head(x - 120, y, 0, step - 7 * k, 1, -1, 30).withFollowingRest(k == 0 ? .5f : restBeats));
            notes.add(head(x, y, 0, k == 0 ? 0 : 4, k + 1, k - 1, clef));
            for (int j = 0; j < 3; j++) {
                for (int octave : new int[]{0, 7}) {
                    var n = head(x + 9 + j * 45, y - 20 - j * 10 + octave * 10, 0,
                            2 + k * 5 + j - octave, k == 1 && j == 2 ? 2 : 1, 1, clef);
                    notes.add(k == 0 ? n.withTupletRatio(3, 2) : n);
                }
            }
            for (int j = 0; j < 5; j++) {
                var n = head(x - 75 + Math.min(3, j) * 27, 303, 1, j - k * 7, j < 3 ? 2 : 1, 1, 18);
                notes.add(k == 1 && j == 2 ? n.withBeamDotsAndStem(2, 1, 1) : n);
            }
            for (int row = y - 8; row <= y + 8; row++) Arrays.fill(ink, row * W + x - 9, row * W + x + 10, (byte) 25);
            for (int row = y; row < y + 60; row++) ink[row * W + x - 10] = 30;
            for (int col = 0; col <= 90; col++)
                for (int row = 0; row < 9; row++) ink[(y - 70 - Math.round(20f * col / 90) + row) * W + x + 20 + col] = 30;
        }
        var rest = new ScoreRestEvent(0, .60f, .4f, .05f, 0, 2, restBeats, ScoreRestEvent.Kind.LITERAL);
        for (int control = 0; control < 6; control++) {
            byte[] raw = ink.clone();
            if (control == 1 || control == 2) {
                int x = control == 1 ? 155 : 495;
                for (int y = 150; y < 260; y++) raw[y * W + x] = (byte) 235;
            }
            if (control == 3 || control == 4) {
                int x = control == 3 ? 190 : 530;
                for (int y = 40; y < 140; y++) Arrays.fill(raw, y * W + x, y * W + x + 75, (byte) 235);
            }
            if (control == 5) notes.set(21, notes.get(21).withStaffStep(1));
            var score = new ScorePageInterpretation(List.of(new MeasureRegion(0, 1, 0, 1)), notes,
                    1, List.of(), List.of(), List.of(), List.of(rest), List.of(), List.of());
            var result = ClosedOctaveTripletBars.restoreRepeatedOctaves(score, ink, raw, W, H);
            if (control != 0) {
                assertSame("control " + control, score, result);
                continue;
            }
            assertEquals(.5, result.rests().get(0).durationBeats(), 0);
            assertEquals(5, result.notes().get(18).staffStep());
            assertEquals(1, result.notes().get(18).unbeamedDurationBeats(), 0);
            assertEquals(-1, result.notes().get(18).stemDirection());
            assertEquals(0, result.notes().get(27).augmentationDots());
            assertEquals(3, result.notes().get(24).tupletDivisor());
            assertSame(result, ClosedOctaveTripletBars.restoreRepeatedOctaves(result, ink, raw, W, H));
        }
    }
}
