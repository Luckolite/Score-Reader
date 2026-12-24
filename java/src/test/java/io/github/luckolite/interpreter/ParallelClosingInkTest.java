// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import static org.junit.Assert.*;

import java.util.Arrays;
import java.util.List;
import org.junit.Test;

public class ParallelClosingInkTest {
    private static final int W = 400, H = 260;
    private final byte[] ink = new byte[W * H], labels = new byte[W * H];

    @Test public void narrowNaturalRequiresSeparatedCapsAndAnOpenCounter() {
        Arrays.fill(ink, (byte) 255);
        for (int y = 77; y <= 123; y++) {
            if (y <= 113) paint(96, y, 3);
            if (y >= 87) paint(104, y, 3);
            if (y >= 89 && y <= 94 || y >= 106 && y <= 111)
                for (int x = 96; x <= 104; x++) paint(x, y, 3);
        }
        assertTrue(ParallelClosingInk.natural(labels, ink, ink, W, H, 120, 100, 16));
        for (int y = 77; y <= 123; y++) for (int x = 96; x <= 104; x++) paint(x, y, 3);
        assertFalse(ParallelClosingInk.natural(labels, ink, ink, W, H, 120, 100, 16));
    }

    private void paint(int x, int y, int kind) {
        ink[y * W + x] = 0;
        labels[y * W + x] = (byte) kind;
    }

    private static ScoreNoteEvent note(int staff, float x, int step) {
        return new ScoreNoteEvent(0, x, step, staff, 3, (100 + staff * 80 - step * 6f) / H, false, 0, 0, 2, 1)
                .withLeadingRest(x < .3f ? 1 : 0).withStemDirection(1);
    }

    @Test public void requireBothAHeadAndItsShaftBetweenAlignedQuarterNotes() {
        var staves = List.of(new PlayingTechniqueDetector.Staff(52, 100, 12, 0, 3),
                new PlayingTechniqueDetector.Staff(132, 180, 12, 1, 3),
                new PlayingTechniqueDetector.Staff(208, 256, 12, 2, 3));
        var score = new ScorePageInterpretation(List.of(new MeasureRegion(0, 1, .05f, .98f)),
                List.of(note(0, .25f, 0), note(1, .25f, 3), note(1, .5f, 4),
                        note(0, .75f, 2), note(1, .75f, 5)))
                .withRests(List.of(new ScoreRestEvent(0, .12f, .25f, .02f, 0, 3, 1)));
        Arrays.fill(ink, (byte) 255);
        for (int y = 89; y <= 99; y++) for (int x = 194; x <= 206; x++) paint(x, y, 2);
        assertSame(score, ParallelClosingInk.apply(score, labels, ink, ink, W, H, staves));
        for (int y = 60; y <= 94; y++) paint(207, y, 1);
        var result = ParallelClosingInk.apply(score, labels, ink, ink, W, H, staves);
        assertEquals(6, result.notes().size());
        assertEquals(1, result.notes().get(3).staffStep());
    }
}
