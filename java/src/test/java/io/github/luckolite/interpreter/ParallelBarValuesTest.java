// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import static org.junit.Assert.*;
import java.util.ArrayList;
import java.util.List;
import org.junit.Test;

public class ParallelBarValuesTest {
    private static final int W = 400, H = 400;

    private static ScoreNoteEvent note(int i, int staff, int dots) {
        return new ScoreNoteEvent(0, .1f + .15f * i, i, staff, 3, .15f + staff * .25f,
                false, dots, 1).withStemDirection(-1);
    }

    private static ScorePageInterpretation example(boolean independent, boolean rest, boolean repeated) {
        var notes = new ArrayList<ScoreNoteEvent>();
        for (int staff = 0; staff < 3; staff++) {
            for (int i = 0; i < 6; i++) {
                var n = note(i, staff, staff == 0 && i == 1 ? 1 : 0);
                if (independent && staff == 2 && i == 1) n = n.withPositionInMeasure(.33f);
                notes.add(n);
            }
        }
        if (repeated) notes.add(note(1, 0, 0));
        var score = new ScorePageInterpretation(List.of(new MeasureRegion(0, 1, 0, 1)), notes)
                .withMeterChanges(List.of(new ScoreMeterChange(0, 6, 8)));
        if (rest) score = score.withRests(List.of(new ScoreRestEvent(0, .35f, .2f, .05f, 0, 3, .5)));
        return score;
    }

    private static ScorePageInterpretation read(ScorePageInterpretation s) {
        return ParallelBarValues.apply(s, new byte[W * H], null, W, H);
    }

    @Test public void onlyExcessDotRemovedInMatchedParts() {
        var score = example(false, false, false);
        var repaired = read(score);
        assertEquals(0, repaired.notes().get(1).augmentationDots());
        assertEquals(1, score.notes().get(1).augmentationDots());
        assertSame(repaired, read(repaired));
    }

    @Test public void oneMatchingPartIsInsufficient() {
        var s = example(true, false, false);
        assertSame(s, read(s));
    }

    @Test public void independentRestOrSimultaneousAttackBlocksRepair() {
        var rest = example(false, true, false);
        var chord = example(false, false, true);
        assertSame(rest, read(rest));
        assertSame(chord, read(chord));
    }

    @Test public void preserveCompleteBarsAndDifferentMeters() {
        var other = example(false, false, false).withMeterChanges(List.of(new ScoreMeterChange(0, 3, 4)));
        assertSame(other, read(other));
    }
}
