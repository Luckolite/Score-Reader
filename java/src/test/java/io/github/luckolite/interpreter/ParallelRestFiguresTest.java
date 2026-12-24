// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import org.junit.Test;
import static org.junit.Assert.*;

public class ParallelRestFiguresTest {
    private static final int W = 500, H = 480;

    private static ScorePageInterpretation example(boolean pickup, boolean mask, boolean conflict) {
        return example(pickup, mask, conflict, 2);
    }

    private static ScorePageInterpretation example(boolean pickup, boolean mask, boolean conflict, int clean) {
        return example(pickup, mask, conflict, clean, -1);
    }

    private static ScorePageInterpretation example(boolean pickup, boolean mask, boolean conflict, int clean, int tails) {
        int bar = tails < 0 ? 0 : 1;
        var labels = new byte[W * H];
        var notes = new ArrayList<ScoreNoteEvent>();
        var staffs = new ArrayList<PlayingTechniqueDetector.Staff>();
        for (int staff = 0; staff < 4; staff++) {
            int y = 60 + staff * 120;
            staffs.add(new PlayingTechniqueDetector.Staff(y - 32, y + 32, 16, staff, 4));
            int symbol = pickup ? 20 : 310;
            if (mask || staff != 3)
                for (int j = y - 14; j < y + 14; j++)
                    Arrays.fill(labels, j * W + symbol - 8, j * W + symbol + 8, OmrMeasurePostProcessor.SYMBOL);
            if (tails >= 0 && tails <= 4)
                Arrays.fill(labels, y * W + symbol - 8, y * W + symbol + 8, OmrMeasurePostProcessor.STAFF);
            if (staff < tails)
                for (int j = y + 20; j <= y + 28; j++)
                    Arrays.fill(labels, j * W + symbol + 7, j * W + symbol + 11, OmrMeasurePostProcessor.STEM_OR_REST);
            if (pickup ? staff >= 2 : staff == 3)
                notes.add(new ScoreNoteEvent(bar, symbol / (float) W, 4, staff, 4, y / (float) H, false,
                        0, pickup ? 0 : 3, ScoreNoteEvent.ACCIDENTAL_FROM_KEY, pickup ? 1 : 0));
            for (int j = 0; j < (pickup ? 2 : 7); j++) {
                int x = pickup ? 180 + 170 * j : 20 + 58 * (j > 4 ? j + 1 : j);
                int step = j % 2 + (conflict && staff == 1 && j == 1 ? 2 : 1);
                int dots = !pickup && staff >= clean && j == 1 ? 1 : 0;
                notes.add(new ScoreNoteEvent(bar, x / (float) W, step, staff, 4, (y + 15f) / H, false,
                        dots, 2, ScoreNoteEvent.ACCIDENTAL_FROM_KEY, 0).withStemDirection(1)
                        .withFollowingRest(bar == 0 && !pickup && staff == 1 && j == 4 ? .25f : 0));
            }
        }
        var region = new MeasureRegion(0, 1, 0, 1);
        var score = new ScorePageInterpretation(bar == 0 ? List.of(region) : List.of(region, region), notes)
                .withMeterChanges(List.of(new ScoreMeterChange(0, 2, 4)));
        if (!pickup && bar == 0) score = score.withRests(List.of(new ScoreRestEvent(0, .62f, .375f, .07f, 1, 4, .25)));
        return ParallelRestFigures.recover(score, labels, W, H, staffs);
    }

    @Test public void meterAliasesRequireSymbolsAndParallelPickup() {
        var result = example(true, true, false);
        assertTrue(result.openingPickup());
        assertEquals(8, result.notes().size());
        assertFalse(example(true, false, false).openingPickup());
        assertFalse(example(true, true, true).openingPickup());
    }

    @Test public void independentRestMasksRestoreOnlyMatchingParts() {
        var result = example(false, true, false);
        assertEquals(28, result.notes().size());
        assertEquals(4, result.rests().size());
        assertEquals(4, result.notes().stream().filter(n -> n.followingRestBeats() == .25f).count());
        assertTrue(result.notes().stream().noneMatch(n -> n.augmentationDots() != 0));
        assertEquals(29, example(false, false, false).notes().size());
        assertEquals(29, example(false, true, true).notes().size());
    }

    @Test public void requiresIndependentUndottedPartAndPrintedRest() {
        assertEquals(4, example(false, true, false, 1).rests().size());
        assertEquals(1, example(false, true, false, 0).rests().size());
        assertEquals(1, example(false, false, false, 1).rests().size());
        assertEquals(1, example(false, true, true, 1).rests().size());
    }

    @Test public void missingRestRequiresSeparateTailsAndIndependentUndottedParts() {
        var repaired = example(false, true, false, 2, 4);
        assertEquals(4, repaired.rests().size());
        assertEquals(28, repaired.notes().size());
        assertEquals(4, repaired.notes().stream().filter(n -> n.followingRestBeats() == .25f).count());
        assertTrue(example(false, true, false, 2, 3).rests().isEmpty());
        assertTrue(example(false, true, false, 2, 5).rests().isEmpty());
        assertTrue(example(false, true, false, 1, 4).rests().isEmpty());
        assertTrue(example(false, true, true, 2, 4).rests().isEmpty());
    }
}
