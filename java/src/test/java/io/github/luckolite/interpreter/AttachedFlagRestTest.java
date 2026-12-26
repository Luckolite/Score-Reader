// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.Arrays;
import java.util.List;
import org.junit.Test;

import static org.junit.Assert.assertEquals;

public final class AttachedFlagRestTest {
    private static byte[] draw(int gap, boolean shoulder, boolean shaft, boolean curl) {
        int w = gap * 10;
        byte[] ink = new byte[w * w];
        Arrays.fill(ink, (byte) 245);
        for (int y = 3 * gap; y < 7 * gap; y++) {
            int x = y * w + 4 * gap;
            double v = (y - 5 * gap) / (double) gap;
            if (shaft) ink[x] = 50;
            if (shoulder && v >= -1.35 && v < -.9)
                Arrays.fill(ink, x, x + (int) (.77 * gap), (byte) 60);
            if (v >= -1 && v <= .9) {
                int dx = (int) Math.round(gap * (.92 - (curl ? .5 : 0) * Math.abs(v + .12)));
                Arrays.fill(ink, x + dx, x + dx + 2, (byte) 55);
            }
            if (y % gap == 0) Arrays.fill(ink, y * w, y * w + w, (byte) 90);
        }
        return ink;
    }

    private static int retained(int gap, byte[] gray, byte[] raw, int beams, int staff) {
        var n = new ScoreNoteEvent(0, .34f, 0, 0, 2, .67f, false, 0, beams, 2);
        var r = new ScoreRestEvent(0, .47f, .50f, .22f, staff, 2, .5);
        var frame = new SixteenthRestDetector.Staff(3 * gap, 7 * gap, gap, 0, 2);
        return PrintedEighthRestRecovery.withoutAttachedFlags(List.of(r), List.of(n),
                List.of(new MeasureRegion(0, 1, 0, 1)), List.of(frame),
                gray, raw, gap * 10, gap * 10).size();
    }

    @Test public void returningStrokeAttachedToPrintedShaft() {
        for (int gap : new int[]{6, 7, 8, 10, 12, 15, 20, 26}) {
            var ink = draw(gap, true, true, true);
            assertEquals("gap " + gap, 0, retained(gap, ink, ink.clone(), 1, 0));
        }
    }

    @Test public void detachedRestAndConflictingOriginalStay() {
        for (int gap : new int[]{6, 7, 8, 20}) {
            var ink = draw(gap, true, true, true);
            for (var control : List.of(draw(gap, false, true, true),
                    draw(gap, true, false, true), draw(gap, true, true, false))) {
                assertEquals(1, retained(gap, ink, control, 1, 0));
                assertEquals(1, retained(gap, control, ink, 1, 0));
            }
            assertEquals(1, retained(gap, ink, ink, 0, 0));
            assertEquals(1, retained(gap, ink, ink, 1, 1));
        }
    }

    @Test public void compactReturnCanFallOnTheLastRoundedRow() {
        var paper = draw(6, true, true, false);
        assertEquals(1, retained(6, paper, paper.clone(), 1, 0));
        Arrays.fill(paper, 36 * 60 + 25, 36 * 60 + 33, (byte) 245);
        paper[36 * 60 + 28] = 65;
        assertEquals(0, retained(6, paper, paper.clone(), 1, 0));
        // One joining row can be an intersecting staff line.
        for (int y : new int[]{22, 23}) Arrays.fill(paper, y * 60 + 25, y * 60 + 30, (byte) 245);
        assertEquals(1, retained(6, paper, paper.clone(), 1, 0));
    }
}
