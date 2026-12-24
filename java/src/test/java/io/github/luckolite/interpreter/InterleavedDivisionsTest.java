// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import io.github.luckolite.interpreter.ScoreBeamSource.*;
import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Optional;
import org.junit.Test;

public class InterleavedDivisionsTest {
    private static ScoreNoteEvent note(float x, int stem, int beams) {
        return new ScoreNoteEvent(0, x, 4 + stem * 3, 0, 2, .25f, false, 0, beams,
                ScoreNoteEvent.ACCIDENTAL_FROM_KEY, beams == 0 ? 1 : 0).withStemDirection(stem);
    }

    private static Group group(int first) {
        var columns = new ArrayList<Column>();
        for (int i = first; i < first + 3; i++) columns.add(new Column(List.of(new Anchor(0, i))));
        return new Group("triple" + first, columns, List.of(1, 1), List.of());
    }

    private static List<GrandStaffPulseClock.Placement> read(boolean triplet, float offbeat) {
        var notes = new ArrayList<ScoreNoteEvent>();
        for (float x : new float[]{.08f, .18f, .32f}) notes.add(note(x, 1, 1));
        for (float x : new float[]{.42f, .54f, .66f}) {
            var n = note(x, 1, 1);
            notes.add(triplet ? n.withTupletRatio(3, 2) : n);
        }
        notes.add(note(.78f, 1, 0));
        notes.add(note(.08f, -1, 1));
        notes.add(note(offbeat, -1, 1));
        notes.add(note(.42f, -1, 0));
        notes.add(note(.78f, -1, 0));
        var sources = new ArrayList<Optional<Anchor>>();
        for (int i = 0; i < notes.size(); i++) sources.add(Optional.of(new Anchor(0, i)));
        var score = new ScorePageInterpretation(List.of(new MeasureRegion(0, 1, 0, 1)), notes)
                .withMeterChanges(List.of(new ScoreMeterChange(0, 3, 4)))
                .withRests(List.of(new ScoreRestEvent(0, .22f, .33f, .05f, 0, 2, .5)))
                .withBeamSource(new ScoreBeamSource(List.of(group(0), group(3)), List.of(), sources));
        var out = new IdentityHashMap<ScoreNoteEvent, GrandStaffPulseClock.Placement>();
        InterleavedDivisions.place(score, out);
        var result = new ArrayList<GrandStaffPulseClock.Placement>();
        for (var n : notes) if (out.containsKey(n)) result.add(out.get(n));
        return result;
    }

    @Test public void twoClosedLinesPreserveTheStraightOffbeat() {
        var line = read(true, .25f);
        assertEquals(11, line.size());
        assertEquals(1./3, line.get(1).onset(), 1e-7);
        assertEquals(.5, line.get(8).onset(), 0);
        assertEquals(2, line.get(6).onset(), 0);
        assertEquals(2, line.get(10).onset(), 0);
    }

    @Test public void requireIndependentTripletAndConsistentInterleaving() {
        assertTrue(read(false, .25f).isEmpty());
        assertTrue(read(true, .15f).isEmpty());
    }

    @Test public void partialTripletClosesOverAQuarterWithTwoRests() {
        var notes = List.of(note(.08f, 1, 1), note(.20f, 1, 1).withTupletRatio(3, 2),
                note(.39f, 1, 1).withTupletRatio(3, 2), note(.52f, 1, 0), note(.08f, -1, 1));
        var anchors = new ArrayList<Optional<Anchor>>();
        for (int i = 0; i < notes.size(); i++) anchors.add(Optional.of(new Anchor(0, i)));
        var score = new ScorePageInterpretation(List.of(new MeasureRegion(0, 1, 0, 1)), notes)
                .withMeterChanges(List.of(new ScoreMeterChange(0, 2, 4)))
                .withRests(List.of(new ScoreRestEvent(0, .29f, .4f, .05f, 0, 2, .5),
                        new ScoreRestEvent(0, .52f, .4f, .05f, 0, 2, 1)))
                .withBeamSource(new ScoreBeamSource(List.of(group(0)), List.of(), anchors));
        var out = new IdentityHashMap<ScoreNoteEvent, GrandStaffPulseClock.Placement>();
        InterleavedDivisions.place(score, out);
        assertEquals(1./3, out.get(notes.get(0)).duration(), 1e-7);
        assertEquals(1, out.get(notes.get(3)).onset(), 0);
        assertEquals(.5, out.get(notes.get(4)).duration(), 0);
    }
}
