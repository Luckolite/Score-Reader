// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.ArrayList;
import java.util.List;
import org.junit.Test;
import static org.junit.Assert.*;

public class ParallelClosingFiguresTest {
    private static ScoreNoteEvent note(int staff, float x, int step, int beams, int dots, int base) {
        return new ScoreNoteEvent(0, x, step, staff, 3, .2f + .3f * staff, false, dots, beams, 2, base)
                .withStemDirection(1);
    }

    private static ScorePageInterpretation page(List<ScoreNoteEvent> notes) {
        return new ScorePageInterpretation(List.of(new MeasureRegion(0, 1, .05f, .95f)), notes);
    }

    @Test public void complementaryDotsAndAlignedContoursCloseTheTriplet() {
        for (boolean aligned : new boolean[]{true, false}) {
            var notes = new ArrayList<ScoreNoteEvent>();
            var rests = new ArrayList<ScoreRestEvent>();
            for (int staff = 0; staff < 2; staff++) {
                float rest = staff == 0 ? .75f : .5f;
                rests.add(new ScoreRestEvent(0, .25f, .3f, .05f, staff, 3, rest));
                notes.add(note(staff, .08f, 2, 0, 0, 1).withFollowingRest(rest));
                notes.add(note(staff, .42f, 4, 2, 0, 0));
                notes.add(note(staff, .55f, 5, 0, staff, 1));
                notes.add(note(staff, .72f, 4, 2, 0, 0));
                notes.add(note(staff, .80f, 3, 2, 0, 0));
                notes.add(note(staff, .88f, aligned ? 2 : 2 + staff, 2, 0, 0));
            }
            var input = page(notes).withRests(rests);
            var result = ParallelClosingFigures.apply(input, null);
            if (!aligned) {
                assertSame(input, result);
                continue;
            }
            assertEquals(.75, result.rests().get(1).durationBeats(), 0);
            assertEquals(1, result.notes().get(2).augmentationDots());
            assertEquals(3, result.notes().get(9).tupletDivisor());
            assertEquals(3, result.notes().get(5).tupletDivisor());
            assertSame(input, ParallelClosingFigures.apply(input, new ScoreMeterChange(0, 3, 4)));
        }
    }

    @Test public void trillNeedsAnIndependentQuarterAnchor() {
        var notes = new ArrayList<>(List.of(note(0, .1f, 6, 0, 1, 2),
                note(0, .62f, 5, 0, 0, 2).withArticulations(NoteOrnament.TRILL),
                note(0, .76f, 4, 3, 0, 0), note(0, .9f, 5, 2, 0, 0),
                note(2, .22f, 2, 0, 0, 1).withLeadingRest(1), note(2, .42f, 3, 0, 0, 1),
                note(2, .62f, 4, 0, 0, 1)));
        var fixed = ParallelClosingFigures.apply(page(notes), null);
        assertEquals(1, fixed.notes().get(1).beamCount());
        assertEquals(2, fixed.notes().get(2).beamCount());
        notes.set(6, note(2, .78f, 4, 0, 0, 1));
        var negative = page(notes);
        assertSame(negative, ParallelClosingFigures.apply(negative, null));
    }
}
