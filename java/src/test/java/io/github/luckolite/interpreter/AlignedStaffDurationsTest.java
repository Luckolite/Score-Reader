// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.ArrayList;
import java.util.List;
import org.junit.Test;
import static org.junit.Assert.*;

public class AlignedStaffDurationsTest {
    private static ScoreNoteEvent note(int hand, float x, int step, int stem, int beams, float beats, float tail) {
        return new ScoreNoteEvent(0, x, step, hand, 2, hand == 0 ? .3f : .7f, false,
                0, beams, 2, beats, 1, tail, 0, hand == 0 ? 30 : 18, false, 0, false, 0, 0,
                1, stem, ScoreNoteEvent.Kind.PITCHED, ScoreNoteEvent.VisualSize.FULL);
    }

    private static ScorePageInterpretation page(List<ScoreNoteEvent> notes, List<ScoreRestEvent> rests) {
        return new ScorePageInterpretation(List.of(new MeasureRegion(0, 1, 0, 1)), notes, 0,
                List.of(), List.of(), List.of(new ScoreMeterChange(0, 2, 4)), rests);
    }

    private static ScorePageInterpretation chord(int stem, float right, boolean dotted) {
        var notes = new ArrayList<ScoreNoteEvent>();
        for (int step : new int[] {0, 2, 4})
            notes.add(note(0, .1f, step, step == 0 ? stem : 1, step == 0 && !dotted ? 1 : 0, 1, 0)
                    .withBeamDotsAndStem(step == 0 && !dotted ? 1 : 0, step != 0 && dotted ? 1 : 0,
                            step == 0 ? stem : 1));
        notes.add(note(0, .6f, 3, 1, dotted ? 1 : 0, 1, 0));
        notes.add(note(1, .1f, 4, -1, 0, 1, 0).withBeamDotsAndStem(0, dotted ? 1 : 0, -1));
        notes.add(note(1, right, 2, -1, dotted ? 1 : 0, 1, 0));
        return page(notes, List.of());
    }

    @Test public void chordEndsAtTheNextIndependentAttack() {
        for (boolean dotted : new boolean[] {false, true}) {
            var original = chord(0, .61f, dotted);
            var fixed = AlignedStaffDurations.apply(original);
            assertEquals(dotted ? 1.5 : 1, ScoreNoteTiming.writtenDurationBeats(fixed.notes().get(0)), 0);
            assertSame(fixed, AlignedStaffDurations.apply(fixed));
            assertEquals(original.notes().subList(1, 6), fixed.notes().subList(1, 6));
        }
    }

    @Test public void preserveCounterpointAndOffsetBoundaries() {
        for (var page : List.of(chord(-1, .6f, false), chord(1, .7f, false), chord(1, .6f, false).withOpeningPickup(true)))
            assertSame(page, AlignedStaffDurations.apply(page));
    }

    @Test public void printedBeamOwnershipOutranksAlignedAttacks() {
        var page = chord(1, .6f, false);
        var a = new ScoreBeamSource.Column(List.of(new ScoreBeamSource.Anchor(0, 0)));
        var b = new ScoreBeamSource.Column(List.of(new ScoreBeamSource.Anchor(0, 3)));
        var group = new ScoreBeamSource.Group("original", List.of(a, b), List.of(1), List.of());
        var marked = page.withBeamSource(ScoreBeamSource.capture(0, 6, List.of(group), List.of()));
        assertSame(marked, AlignedStaffDurations.apply(marked));
    }

    private static ScorePageInterpretation parallel(boolean closing, boolean irregular, boolean bothRests) {
        var notes = new ArrayList<ScoreNoteEvent>();
        var rests = new ArrayList<ScoreRestEvent>();
        for (int hand = 0; hand < 2; hand++) {
            for (int i = 0; i < 4; i++) {
                int beams = (closing ? 2 : 1) - (i == 1 && hand == 1 ? 1 : 0);
                float x = .1f + i * (closing ? .12f : .22f);
                if (irregular && i == 2) x += .07f;
                notes.add(note(hand, x, i, hand == 0 ? 1 : -1, beams, beams == 0 ? 1 : 0, 0));
            }
            if (closing) {
                for (int step : new int[] {0, 4})
                    notes.add(note(hand, .72f, step, -1, hand + 1, 0, .5f));
                if (hand == 0 || bothRests)
                    rests.add(new ScoreRestEvent(0, .9f, .3f + hand * .4f, .1f, hand, 2, .5));
            }
        }
        return page(notes, rests);
    }

    @Test public void parallelBeamsIdentifyTheMissingSubdivisionInEitherHand() {
        var page = parallel(false, false, false);
        var fixed = AlignedStaffDurations.apply(page);
        assertEquals(1, fixed.notes().get(5).beamCount());
        assertSame(fixed, AlignedStaffDurations.apply(fixed));
    }

    @Test public void matchingFinalRestsDisambiguateTheFlagOnTheChord() {
        var page = parallel(true, false, true);
        var fixed = AlignedStaffDurations.apply(page);
        assertEquals(2, fixed.notes().get(7).beamCount());
        assertEquals(1, fixed.notes().get(10).beamCount());
        assertEquals(1, fixed.notes().get(11).beamCount());
        assertEquals(page.rests(), fixed.rests());
        assertSame(fixed, AlignedStaffDurations.apply(fixed));
    }

    @Test public void preserveIrregularRunsAndUnpairedRests() {
        for (var page : List.of(parallel(true, true, true), parallel(false, true, false), parallel(true, false, false)))
            assertSame(page, AlignedStaffDurations.apply(page));
    }
}
