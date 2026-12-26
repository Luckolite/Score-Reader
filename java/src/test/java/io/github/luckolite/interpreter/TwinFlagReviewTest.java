// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import static org.junit.Assert.*;
import java.util.Arrays;
import org.junit.Test;

public final class TwinFlagReviewTest {
    private static boolean read(int g, int direction, boolean second, boolean shaft, boolean bridge) {
        int w = 18 * g, x = w / 2, y = w / 2;
        int axis = x + direction * Math.round(.55f * g);
        int end = y - direction * Math.round(3.5f * g);
        var gray = new byte[w * w];
        Arrays.fill(gray, (byte) 250);
        if (shaft) for (int i = end; i != y; i += direction)
            gray[i * w + axis] = 0;
        for (int col = 1; col <= g; col++) {
            for (int r = 0; r < 3 * g; r++) {
                double phase = (r - col) / (double) g;
                if (phase > .1 && phase < .44 || second && phase > .91 && phase < 1.24
                        || bridge && phase > .42 && phase < .95)
                    gray[(end + direction * r) * w + axis + col] = 0;
            }
        }
        // A staff rule through a lone flag does not form a second hook.
        int rule = (end + direction * Math.round(1.55f * g)) * w;
        Arrays.fill(gray, rule, rule + w, (byte) 40);
        var frame = new StaffGeometryReview.Pair(.4f, .8f, g / (float) w, g / (float) w, 65, w, gray);
        var note = new ScoreNoteEvent(0, .5f, 3, 0, 2, .5f, false, 0, 2,
                ScoreNoteEvent.ACCIDENTAL_FROM_KEY, 0).withStemDirection(direction);
        return RecognitionReview.twinFlag(frame, .5, note);
    }

    @Test public void twoRibbonsNeedOneStemAndAnOpenSeam() {
        for (int gap : new int[]{10, 13, 15, 20}) for (int sign : new int[]{-1, 1}) {
            assertTrue(read(gap, sign, true, true, false));
            assertFalse(read(gap, sign, false, true, false));
            assertFalse(read(gap, sign, true, false, false));
            assertFalse(read(gap, sign, true, true, true));
        }
    }

    @Test public void invalidOrCroppedStaffCannotProveFlags() {
        var note = new ScoreNoteEvent(0, .5f, 3, 0, 2, .5f, false, 0, 2,
                ScoreNoteEvent.ACCIDENTAL_FROM_KEY, 0);
        var missing = new StaffGeometryReview.Pair(.4f, .8f, .1f, .1f, 65, 120, null);
        var cropped = new StaffGeometryReview.Pair(.4f, .8f, .1f, .1f, 65, 120, new byte[120 * 24]);
        for (int direction : new int[]{-1, 1}) {
            var n = note.withStemDirection(direction);
            assertFalse(RecognitionReview.twinFlag(missing, .5, n));
            assertFalse(RecognitionReview.twinFlag(cropped, .5, n));
        }
    }

    @Test public void aThinReturnMustEnterFromTheShaftSideAndLeaveTheDotSpaceClear() {
        for (int gap = 9; gap <= 24; gap++) for (int sign : new int[]{-1, 1}) {
            int w = gap * 12;
            var paper = new byte[w*w];
            var frame = new StaffGeometryReview.Pair(.4f, .8f, gap/(float)w, gap/(float)w, 65, w, paper);
            for (int step : new int[]{2, 3}) {
                var note = new ScoreNoteEvent(0, .5f, step, 0, 2, .5f, false, 0, 2, 2, 0)
                        .withStemDirection(sign);
                int x = w / 2 + gap;
                for (int side : new int[]{-1, 1}) {
                    int center = w / 2 + (step == 2 ? side * Math.round(.5f * gap) : 0);
                    Arrays.fill(paper, (byte) 255);
                    for (int dy = 0; dy <= .35f * gap; dy++) paper[(center - sign * dy)*w+x+dy/3] = 60;
                    assertTrue(RecognitionReview.clearDotSpace(frame, .5, note));
                    int dot = x + Math.round(.51f * gap);
                    for (int dy = -1; dy <= 1; dy++) paper[(center+dy)*w+dot] = 80;
                    assertFalse(RecognitionReview.clearDotSpace(frame, .5, note));
                }
            }
        }
    }

    private static boolean readExtra(int g, int direction, boolean second, boolean shaft, boolean bridge, boolean third, boolean wedge) {
        int w = 18 * g, x = w / 2, y = w / 2;
        int axis = x + direction * Math.round(.55f * g);
        int end = y - direction * Math.round(3.5f * g);
        var gray = new byte[w * w];
        Arrays.fill(gray, (byte) 250);
        if (shaft) for (int i = end; i != y; i += direction)
            gray[i * w + axis] = 0;
        for (int col = 1; col <= g; col++) {
            for (int r = 0; r < 3 * g; r++) {
                double phase = (r - col) / (double) g;
                if (phase > .1 && phase < .44 || second && phase > .91 && phase < 1.24
                        || bridge && phase > .42 && phase < .95
                        || third && phase > 1.67 && phase < 2.04)
                    gray[(end + direction * r) * w + axis + col] = 0;
            }
        }
        if (wedge) {
            var pixels = new int[g];
            for (int i = 0; i < g; i++) pixels[i] = (end + direction * (g + i)) * w + axis;
            int top = end + (direction == 1 ? g : -2 * g);
            var glyph = new NoteArticulationDetector.Glyph(axis, top, axis + g, top + g, g, pixels);
            return NoteArticulationDetector.shaftOwnsWedge(glyph, gray, w, w, x, y, g);
        }
        var frame = new StaffGeometryReview.Pair(.4f, .8f, g / (float) w, g / (float) w, 65, w, gray);
        var note = new ScoreNoteEvent(0, .5f, 3, 0, 2, .5f, false, 0, 2,
                ScoreNoteEvent.ACCIDENTAL_FROM_KEY, 0).withStemDirection(direction);
        return RecognitionReview.visibleReturns(frame, .5, note, true);
    }

    @Test public void aThirdFlagNeedsASeparateStrokeOnTheSameShaft() {
        for (int gap : new int[]{10, 13, 15, 20}) for (int sign : new int[]{-1, 1}) {
            assertTrue(readExtra(gap, sign, true, true, false, true, false));
            assertFalse(readExtra(gap, sign, true, true, false, false, false));
            assertFalse(readExtra(gap, sign, false, true, false, true, false));
            assertFalse(readExtra(gap, sign, true, false, false, true, false));
            assertFalse(readExtra(gap, sign, true, true, true, true, false));
            assertTrue(readExtra(gap, sign, true, true, false, false, true));
            assertFalse(readExtra(gap, sign, false, true, false, false, true));
            assertFalse(readExtra(gap, sign, true, false, false, false, true));
        }
    }
}
