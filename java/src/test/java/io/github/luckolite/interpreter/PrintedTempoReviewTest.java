// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import static org.junit.Assert.*;

import java.util.Arrays;
import java.util.List;
import org.junit.Test;

public class PrintedTempoReviewTest {
    private static final int W = 360, H = 240;
    private final byte[] ink = new byte[W * H];
    private final PlayingTechniqueDetector.Word digits =
            new PlayingTechniqueDetector.Word("128", 122f/W, 40f/H, 145f/W, 55f/H);

    private static ScorePageInterpretation page() {
        return new ScorePageInterpretation(List.of(new MeasureRegion(.15f, .90f, .32f, .72f)),
                List.of(), 1, List.of(), List.of(), List.of(), List.of(), List.of(), List.of());
    }

    private void box(int x, int y, int w, int h, int color) {
        for (int i = y; i < y + h; i++) Arrays.fill(ink, i * W + x, i * W + x + w, (byte) color);
    }

    private void heading() {
        Arrays.fill(ink, (byte) 255);
        box(74, 48, 20, 12, 0);
        box(79, 50, 10, 8, 255);
        box(103, 45, 12, 2, 0);
        box(103, 51, 12, 2, 0);
        for (int x = 122; x <= 142; x += 10) box(x, 40, 3, 15, 0);
    }

    @Test public void labelsBelongOnlyToSelectedSourceWithoutAcceptedTempo() {
        heading();
        var score = page();
        var review = new PrintedTempoReview();
        review.observe(score, List.of(digits, digits), ink, W, H);
        assertEquals(1, review.selected(score).size());
        assertEquals(0, review.selected(score).get(0).measureIndex());
        assertTrue(review.selected(page()).isEmpty());
        assertTrue(review.selected(score.withTempoChanges(List.of(new ScoreTempoChange(0, 0, 128)))).isEmpty());
        assertTrue(score.tempoChanges().isEmpty());
    }

    @Test public void unverifiedHeadingPartsDoNotCreateLabels() {
        var score = page();
        for (int[] part : new int[][]{{122, 40, 23, 15}, {103, 45, 12, 2}, {74, 52, 8, 4}}) {
            heading();
            box(part[0], part[1], part[2], part[3], 255);
            assertTrue(PrintedTempoReview.inspect(List.of(digits), ink, W, H,
                    score.measures(), List.of()).isEmpty());
        }
        heading();
        box(79, 50, 10, 8, 0);
        assertTrue(PrintedTempoReview.inspect(List.of(digits), ink, W, H, score.measures(), List.of()).isEmpty());
        assertTrue(PrintedTempoReview.inspect(List.of(digits), ink, W - 1, H, score.measures(), List.of()).isEmpty());
    }
}
