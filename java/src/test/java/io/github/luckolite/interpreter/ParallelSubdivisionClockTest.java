// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import static org.junit.Assert.*;
import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import org.junit.Test;

public class ParallelSubdivisionClockTest {
    private static ScorePageInterpretation passage(boolean both, boolean swap, boolean reversed) {
        var measures = new ArrayList<MeasureRegion>();
        var notes = new ArrayList<ScoreNoteEvent>();
        var groups = new ArrayList<ScoreBeamSource.Group>();
        for (int bar = 0; bar < 3; bar++) {
            measures.add(new MeasureRegion(.02f + .32f * bar, .32f + .32f * bar, .1f, .9f));
            for (int staff = 0; staff < 2; staff++) {
                float y = .3f + staff * .4f;
                if (staff == (swap ? 0 : 1)) {
                    notes.add(note(bar, .08f, staff, y, 0, 1, -1));
                    notes.add(note(bar, .49f, staff, y, 0, 1, -1));
                }
                notes.add(note(bar, .08f, staff, y, 1, 0, 1));
                notes.add(note(bar, .29f, staff, y, 1, 0, 1));
                var columns = new ArrayList<ScoreBeamSource.Column>();
                for (int j = 0; j < 3; j++) {
                    var anchor = new ScoreBeamSource.Anchor(0, notes.size());
                    columns.add(new ScoreBeamSource.Column(List.of(anchor)));
                    notes.add(note(bar, .49f + .16f * j, staff, y, 1, 0, 1));
                }
                if (reversed && staff == 1 && bar == 2) java.util.Collections.reverse(columns);
                if (both || staff == 0) groups.add(new ScoreBeamSource.Group("beam-" + bar + "-" + staff,
                        columns, List.of(1, 1), List.of()));
            }
        }
        return new ScorePageInterpretation(measures, notes)
                .withBeamSource(ScoreBeamSource.capture(0, notes.size(), groups, List.of()));
    }

    private static ScoreNoteEvent note(int bar, float x, int staff, float y, int beams, int duration, int stem) {
        return new ScoreNoteEvent(bar, x, stem < 0 ? 0 : 6, staff, 2, y, false, 0, beams,
                ScoreNoteEvent.ACCIDENTAL_FROM_KEY, duration).withStemDirection(stem);
    }

    @Test public void independentVoiceMayBeOnEitherStaff() {
        for (boolean swap : new boolean[]{false, true}) {
            var score = passage(true, swap, false);
            var result = ParallelSubdivisionClock.apply(score, 0, null);
            assertEquals(List.of(new ScoreMeterChange(0, 2, 4)), result.meterChanges());
            assertEquals(18, result.notes().stream().filter(n -> n.tupletDivisor() == 3).count());
            var placements = new IdentityHashMap<ScoreNoteEvent, GrandStaffPulseClock.Placement>();
            ParallelSubdivisionClock.place(result, placements);
            assertEquals(result.notes().size(), placements.size());
            for (var n : result.notes()) {
                var p = placements.get(n);
                if (n.positionInMeasure() > .8) {
                    assertEquals(5.0 / 3, p.onset(), 1e-6);
                    assertEquals(1.0 / 3, p.duration(), 1e-6);
                }
            }
        }
    }

    @Test public void requireIndependentOrderedBeamsAndCompatibleMeter() {
        for (var score : List.of(passage(false, false, false), passage(true, false, true),
                passage(true, true, false).withMeterChanges(List.of(new ScoreMeterChange(0, 6, 8))))) {
            assertSame(score, ParallelSubdivisionClock.apply(score, 0, null));
        }
        var score = passage(true, false, false);
        assertSame(score, ParallelSubdivisionClock.apply(score, 1, null));
        assertSame(score, ParallelSubdivisionClock.apply(score, 0, new ScoreMeterChange(0, 3, 4)));
    }
}
