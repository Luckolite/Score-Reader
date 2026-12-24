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
            if (pickup ? staff >= 2 : staff == 3)
                notes.add(new ScoreNoteEvent(0, symbol / (float) W, 4, staff, 4, y / (float) H, false,
                        0, pickup ? 0 : 3, ScoreNoteEvent.ACCIDENTAL_FROM_KEY, pickup ? 1 : 0));
            for (int j = 0; j < (pickup ? 2 : 7); j++) {
                int x = pickup ? 180 + 170 * j : 20 + 58 * (j > 4 ? j + 1 : j);
                int step = j % 2 + (conflict && staff == 1 && j == 1 ? 2 : 1);
                int dots = !pickup && staff >= clean && j == 1 ? 1 : 0;
                notes.add(new ScoreNoteEvent(0, x / (float) W, step, staff, 4, (y + 15f) / H, false,
                        dots, 2, ScoreNoteEvent.ACCIDENTAL_FROM_KEY, 0).withStemDirection(1)
                        .withFollowingRest(!pickup && staff == 1 && j == 4 ? .25f : 0));
            }
        }
        var score = new ScorePageInterpretation(List.of(new MeasureRegion(0, 1, 0, 1)), notes)
                .withMeterChanges(List.of(new ScoreMeterChange(0, 2, 4)));
        if (!pickup) score = score.withRests(List.of(new ScoreRestEvent(0, .62f, .375f, .07f, 1, 4, .25)));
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
}
