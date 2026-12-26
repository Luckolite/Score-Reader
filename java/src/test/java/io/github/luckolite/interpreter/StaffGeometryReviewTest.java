// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import java.util.Arrays;
import java.util.List;
import org.junit.Test;

public class StaffGeometryReviewTest {
    private static final int WIDTH = 240, HEIGHT = 320;

    @Test
    public void flagAmbiguousCentersWithScaleAndPadding() {
        for (int g : new int[] {8, 12, 16, 24})
            for (int pad : new int[] {0, 1, 5})
                for (int step : new int[] {-1, 0, 3, 6, 8, 9}) {
                    var f = new Frame(g, pad, step, .5f);
                    var flags = f.inspect();
                    assertEquals(1, flags.size());
                    var flag = flags.get(0);
                    assertEquals(0, flag.sourceNoteIndex());
                    assertEquals(0, flag.measureIndex());
                    assertEquals(0, flag.staffIndex());
                    assertEquals(step, flag.step());
                    assertEquals(step + .5f, flag.opticalPosition(), .001f);
                    assertEquals(g, flag.gap(), .001f);
                    assertEquals(step, f.page.notes().get(0).staffStep());
                }
    }

    @Test
    public void clearCenteredHeadsStayQuiet() {
        for (int g : new int[] {8, 12, 16, 24})
            for (int step = -2; step <= 10; step++)
                for (float offset : new float[] {-.2f, 0, .2f})
                    assertTrue(new Frame(g, 2, step, offset).inspect().isEmpty());
    }

    @Test
    public void rejectMissingRuleOneSidedFrameAndMissingSource() {
        Frame frame = new Frame(12, 0, 8, .5f);
        Arrays.fill(frame.labels, 124 * WIDTH, 125 * WIDTH, (byte) 0);
        assertTrue(frame.inspect().isEmpty());
        frame = new Frame(12, 0, 8, .5f);
        for (int row = 0; row < HEIGHT; row++)
            Arrays.fill(frame.labels, row * WIDTH, row * WIDTH + 100, (byte) 0);
        assertTrue(frame.inspect().isEmpty());
        frame = new Frame(12, 0, 8, .5f);
        Arrays.fill(frame.gray, (byte) 255);
        assertTrue(frame.inspect().isEmpty());
        assertTrue(StaffGeometryReview.inspect(frame.page, frame.labels, new byte[2], WIDTH, HEIGHT).isEmpty());
        assertTrue(StaffGeometryReview.inspect(frame.page, null, frame.gray, WIDTH, HEIGHT).isEmpty());
    }

    @Test
    public void missingOrClippedHeadCannotVote() {
        var frame = new Frame(12, 0, 8, .5f);
        for (int i = 0; i < frame.labels.length; i++)
            if (frame.labels[i] == OmrMeasurePostProcessor.NOTEHEAD) frame.labels[i] = 0;
        assertTrue(frame.inspect().isEmpty());
        var clipped = new ScoreNoteEvent(0, .5f, 8, 0, 1, (HEIGHT - 3.1f) / HEIGHT, false,
                0, 0, ScoreNoteEvent.ACCIDENTAL_FROM_KEY);
        var page = new ScorePageInterpretation(frame.page.measures(), List.of(clipped));
        assertTrue(StaffGeometryReview.inspect(page, frame.labels, frame.gray, WIDTH, HEIGHT).isEmpty());
    }

    private static final class Frame {
        final byte[] labels = new byte[WIDTH * HEIGHT], gray = new byte[labels.length];
        final ScorePageInterpretation page;

        Frame(int g, int pad, int step, float offset) {
            int x = 110 + pad, bottom = 100 + 4 * g;
            float y = bottom - (step + offset) * g / 2;
            Arrays.fill(gray, (byte) 240);
            for (int r = 100; r <= bottom; r += g) {
                Arrays.fill(labels, r * WIDTH, (r + 1) * WIDTH, OmrMeasurePostProcessor.STAFF);
                Arrays.fill(gray, r * WIDTH, (r + 1) * WIDTH, (byte) 150);
            }
            for (int r = Math.round(y) - 3; r <= Math.round(y) + 3; r++) {
                Arrays.fill(labels, r * WIDTH + x - 4, r * WIDTH + x + 4, OmrMeasurePostProcessor.NOTEHEAD);
                Arrays.fill(gray, r * WIDTH + x - 4, r * WIDTH + x + 4, (byte) 70);
            }
            var n = new ScoreNoteEvent(0, (x - 60f) / 120f, step, 0, 1, y / HEIGHT, false,
                    0, 0, ScoreNoteEvent.ACCIDENTAL_FROM_KEY);
            page = new ScorePageInterpretation(List.of(new MeasureRegion(.25f, .75f, .2f, .85f)), List.of(n));
        }

        List<StaffGeometryReview.Flag> inspect() {
            return StaffGeometryReview.inspect(page, labels, gray, WIDTH, HEIGHT);
        }
    }
}
