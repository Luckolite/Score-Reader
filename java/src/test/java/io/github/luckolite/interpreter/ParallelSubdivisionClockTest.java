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

    private static ScorePageInterpretation alternatingChords(boolean mirror, boolean omitRoot,
                                                              boolean missingRest) {
        return alternatingChords(mirror, omitRoot, missingRest, 3);
    }

    private static ScorePageInterpretation alternatingChords(boolean mirror, boolean omitRoot,
                                                              boolean missingRest, int pulses) {
        var bars = new ArrayList<MeasureRegion>();
        var notes = new ArrayList<ScoreNoteEvent>();
        var rests = new ArrayList<ScoreRestEvent>();
        var groups = new ArrayList<ScoreBeamSource.Group>();
        for (int m = 0; m < 2; m++) {
            bars.add(new MeasureRegion(.02f + .48f * m, .48f + .48f * m, .1f, .9f));
            for (int hand = 0; hand < 2; hand++) {
                int staff = mirror ? 1 - hand : hand;
                float y = .25f + staff * .5f;
                for (int b = 0; b < pulses; b++) {
                    float x = .1f + .9f * b / pulses;
                    if (hand == 1 && b == 0) {
                        notes.add(note(m, x, staff, y, 0, 1, -1));
                    } else if (hand == 0 && b == pulses - 1) {
                        notes.add(note(m, x, staff, y, 1, 0, 1).withFollowingRest(.5f));
                        if (!missingRest) rests.add(new ScoreRestEvent(m, x + .45f / pulses, y, .03f, staff, 2, .5f));
                    } else {
                        var columns = new ArrayList<ScoreBeamSource.Column>();
                        for (int j = 0; j < 3; j++) {
                            var owners = new ArrayList<ScoreBeamSource.Anchor>();
                            for (int step : new int[]{1, 4}) {
                                if (omitRoot && b == 0 && j == 0 && step == 1) continue;
                                owners.add(new ScoreBeamSource.Anchor(0, notes.size()));
                                notes.add(new ScoreNoteEvent(m, x + .3f / pulses * j, step, staff, 2, y, false,
                                        0, 1, ScoreNoteEvent.ACCIDENTAL_FROM_KEY, 0).withStemDirection(-1));
                            }
                            if (j != 0 || b != 0) columns.add(new ScoreBeamSource.Column(owners));
                        }
                        groups.add(new ScoreBeamSource.Group("chord-" + groups.size(), columns,
                                b == 0 ? List.of(1) : List.of(1, 1), List.of()));
                    }
                }
            }
        }
        return new ScorePageInterpretation(bars, notes).withRests(rests)
                .withMeterChanges(List.of(new ScoreMeterChange(0, 3, 4)))
                .withBeamSource(ScoreBeamSource.capture(0, notes.size(), groups, List.of()));
    }

    @Test public void quarterSubdivisionsPreserveCutTime() {
        var cut = List.of(new ScoreMeterChange(0, 2, 2));
        var page = alternatingChords(false, false, false, 4).withMeterChanges(cut);
        var result = ParallelSubdivisionClock.apply(page, 0, null);
        assertEquals(cut, result.meterChanges());
        assertEquals(72, result.notes().stream().filter(n -> n.tupletDivisor() == 3).count());
    }

    @Test public void chordTripletsRespectStraightNotesAndRestsOnEitherHand() {
        for (boolean mirror : new boolean[]{false, true}) {
            var score = alternatingChords(mirror, false, false);
            var result = ParallelSubdivisionClock.apply(score, 0, null);
            assertEquals(48, result.notes().stream().filter(n -> n.tupletDivisor() == 3).count());
            assertEquals(score.rests(), result.rests());
            var placed = new IdentityHashMap<ScoreNoteEvent, GrandStaffPulseClock.Placement>();
            ParallelSubdivisionClock.place(result, placed);
            assertEquals(result.notes().size(), placed.size());
            for (var n : result.notes()) {
                var p = placed.get(n);
                assertEquals((n.positionInMeasure() - .1) / .3, p.onset(), 1e-5);
                assertEquals(n.beamCount() == 0 ? 1 : n.followingRestBeats() > 0 ? .5 : 1.0 / 3, p.duration(), 1e-5);
            }
            for (var g : result.beamSource().groups()) if (g.columns().size() == 2) assertNull(g.tupletMark());
        }
    }

    @Test public void aPartialBridgeRequiresRepeatedChordTonesAndIndependentClosure() {
        for (var score : List.of(alternatingChords(false, true, false), alternatingChords(false, false, true),
                alternatingChords(true, false, false).withMeterChanges(List.of(new ScoreMeterChange(0, 9, 8)))))
            assertSame(score, ParallelSubdivisionClock.apply(score, 0, null));
    }
}
