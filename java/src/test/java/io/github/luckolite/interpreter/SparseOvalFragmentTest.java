// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import java.util.Arrays;
import java.util.List;
import org.junit.Test;

public class SparseOvalFragmentTest {
    private enum Variant { COMPLETE, FILLED_SOURCE, MISSING_STEM, OPEN_RIM, CRESCENTS, BLOCKED_CRESCENTS, BILATERAL, INTACT_HEAD }

    @Test
    public void fragmentsCannotVetoAnEnclosedOvalWithItsOwnShaft() {
        for (int direction : new int[] {-1, 1}) {
            var notes = decode(direction, Variant.COMPLETE);
            assertEquals(1, notes.size());
            assertEquals(ScoreNoteEvent.DURATION_HALF, notes.get(0).unbeamedDurationBeats(), 0);
            assertEquals(-direction, notes.get(0).stemDirection());
        }
    }

    @Test
    public void mergeOpposingRimIslandsOnlyOnce() {
        var notes = decode(-1, Variant.BILATERAL);
        assertEquals(1, notes.size());
        assertEquals(ScoreNoteEvent.DURATION_HALF, notes.get(0).unbeamedDurationBeats(), 0);
        assertEquals(1, notes.get(0).stemDirection());
        assertEquals(.5f, notes.get(0).positionInMeasure(), .006f);
    }

    @Test
    public void requireTheSameSlantedOpeningBeforeAcceptingBroadFragments() {
        var notes = decode(-1, Variant.CRESCENTS);
        assertEquals(1, notes.size());
        assertEquals(ScoreNoteEvent.DURATION_HALF, notes.get(0).unbeamedDurationBeats(), 0);
        assertEquals(.5f, notes.get(0).positionInMeasure(), .006f);
        var blocked = decode(-1, Variant.BLOCKED_CRESCENTS);
        assertTrue(blocked.stream().noneMatch(n -> n.unbeamedDurationBeats() == ScoreNoteEvent.DURATION_HALF));
    }

    @Test
    public void rejectConflictingOrIncompleteInk() {
        assertTrue(decode(-1, Variant.FILLED_SOURCE).isEmpty());
        assertTrue(decode(-1, Variant.MISSING_STEM).isEmpty());
        assertTrue(decode(-1, Variant.OPEN_RIM).isEmpty());
    }

    @Test
    public void preserveIntactHeadWithoutDoubling() {
        assertEquals(1, decode(-1, Variant.INTACT_HEAD).size());
    }

    private static List<ScoreNoteEvent> decode(int direction, Variant variant) {
        int width = 450, height = 300, gap = 24;
        int cx = 225, cy = 150 - 36 * direction;
        byte[] labels = new byte[width * height], gray = new byte[labels.length];
        Arrays.fill(gray, (byte) 250);
        for (int y = 102; y <= 198; y += gap) {
            Arrays.fill(labels, y * width + 12, (y + 1) * width - 12, OmrMeasurePostProcessor.STAFF);
            Arrays.fill(gray, y * width + 12, (y + 1) * width - 12, (byte) 50);
        }
        int sx = cx - 15 * direction;
        if (variant != Variant.MISSING_STEM)
            for (int k = 0; k < 84; k++) {
                int p = (cy + direction * k) * width + sx;
                Arrays.fill(gray, p - 1, p + 2, (byte) 22);
                Arrays.fill(labels, p - 1, p + 2, OmrMeasurePostProcessor.STEM_OR_REST);
            }
        for (int dx = -18; dx <= 18; dx++) {
            for (int dy = -14; dy <= 14; dy++) {
                double v = dy + dx * .40;
                double radius = dx * dx / 289.0 + v * v / 95;
                if (radius > 1) continue;
                int p = (cy + dy) * width + cx + dx;
                if (radius > .5 && (variant != Variant.OPEN_RIM || dx < 10)) {
                    labels[p] = OmrMeasurePostProcessor.SYMBOL;
                    gray[p] = 22;
                }
                if (variant == Variant.INTACT_HEAD || variant != Variant.CRESCENTS
                        && variant != Variant.BLOCKED_CRESCENTS && dx >= 5 && dx <= 9 && dy >= -6 && dy <= -3)
                    labels[p] = OmrMeasurePostProcessor.NOTEHEAD;
            }
        }
        if (variant == Variant.BILATERAL) {
            for (int j = 0; j < 8; j++) {
                int row = (cy + j) * width;
                Arrays.fill(labels, row + cx - 13, row + cx - 3, OmrMeasurePostProcessor.NOTEHEAD);
            }
            for (int j = -6; j < 0; j++) {
                int row = (cy + j) * width;
                Arrays.fill(labels, row + cx + 5, row + cx + 10, OmrMeasurePostProcessor.NOTEHEAD);
            }
        }
        if (variant == Variant.CRESCENTS || variant == Variant.BLOCKED_CRESCENTS) {
            for (int j = 0; j < 9; j++) {
                int row = (cy + j) * width;
                Arrays.fill(labels, row + cx - 15, row + cx - 12, OmrMeasurePostProcessor.NOTEHEAD);
            }
            for (int j = -10; j < 5; j++) {
                int row = (cy + j) * width;
                Arrays.fill(labels, row + cx + 11, row + cx + 15, OmrMeasurePostProcessor.NOTEHEAD);
            }
        }
        var source = gray.clone();
        if (variant == Variant.FILLED_SOURCE || variant == Variant.BLOCKED_CRESCENTS)
            for (int j = -8; j <= 8; j++)
                Arrays.fill(source, (cy + j) * width + cx - 11, (cy + j) * width + cx + 12, (byte) 22);
        return OmrScoreInterpreter.analyze(labels, gray, width, height,
                List.of(new MeasureRegion(.04f, .96f, .12f, .88f)), source).notes();
    }
}
