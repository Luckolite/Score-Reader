// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.ArrayList;
import java.util.List;
import org.junit.Test;
import static org.junit.Assert.*;

public class CompoundStemClockTest {
    private static ScoreNoteEvent note(float x, int staff, int stem, int beams) {
        return new ScoreNoteEvent(0, x, stem > 0 ? 7 : 1, staff, 2, .3f + staff * .4f,
                false, beams == 0 ? 1 : 0, beams, 2, beams == 0 ? 1 : 0).withStemDirection(stem);
    }

    private static ArrayList<ScoreNoteEvent> example() {
        var row = new ArrayList<ScoreNoteEvent>();
        row.add(note(.04f, 0, 1, 2));
        row.add(note(.095f, 0, 1, 1));
        for (int i = 0; i < 12; i++) {
            float x = i == 0 ? .04f : .15f + (i - 1) * .08f;
            if (i % 3 == 0) row.add(note(x, 0, -1, 0));
            if (i > 0) row.add(note(x, 0, 1, 1));
            row.add(note(x, 1, -1, 1));
        }
        return row;
    }

    @Test public void aShortBeamIsConfirmedAcrossThreeVoices() {
        var row = example();
        var plan = CompoundStemClock.resolve(row, List.of(), 4);
        assertNotNull(plan);
        assertEquals(row.size(), plan.size());
        assertEquals(.25, plan.get(row.get(1)).duration(), 0);
        assertEquals(1.5, plan.get(row.get(2)).duration(), 0);
        assertEquals(.5, plan.get(row.get(3)).duration(), 0);
        assertEquals(5.5, plan.get(row.get(row.size() - 1)).onset(), 0);
    }

    @Test public void preserveTheRestAndRejectAnUnfilledBar() {
        var row = example();
        row.remove(0);
        assertNull(CompoundStemClock.resolve(row, List.of(), 4));
        var rest = new ScoreRestEvent(0, .04f, .25f, .04f, 0, 2, .25, ScoreRestEvent.Kind.LITERAL);
        assertNotNull(CompoundStemClock.resolve(row, List.of(rest), 4));
        row.remove(row.size() - 1);
        assertNull(CompoundStemClock.resolve(row, List.of(rest), 4));
    }

    @Test public void rejectOverlappingAttacksOrUnconfirmedStemOwners() {
        var row = example();
        row.add(note(.095f, 0, -1, 1));
        assertNull(CompoundStemClock.resolve(row, List.of(), 4));
        row.remove(row.size() - 1);
        row.set(1, note(.095f, 0, 0, 1));
        assertNull(CompoundStemClock.resolve(row, List.of(), 4));
    }

    @Test public void aMissingRestNeedsSustainedCompanionsAndRoomOnThePage() {
        var row = example();
        row.set(1, note(.095f, 0, 1, 2));
        row.removeIf(n -> Math.abs(n.positionInMeasure() - .23f) < .01f);
        assertNull(CompoundStemClock.resolve(row, List.of(), 4));
        row.removeIf(n -> n.staffIndex() == 1 && Math.abs(n.positionInMeasure() - .15f) < .01f);
        row.add(new ScoreNoteEvent(0, .15f, 5, 1, 2, .69f, false, 0, 0, 2, 1).withStemDirection(-1));
        var plan = CompoundStemClock.resolve(row, List.of(), 4);
        assertNotNull(plan);
        assertEquals(.5, plan.get(row.get(4)).duration(), 0);
        assertEquals(1.5, plan.get(row.get(5)).onset(), 0);
    }

    @Test public void simultaneousRestsFollowTheUpperAndLowerStemLines() {
        var row = new ArrayList<ScoreNoteEvent>();
        for (int i = 0; i < 6; i++) {
            float x = .05f + .15f * i;
            row.add(note(x, 0, 1, 1));
            if (i < 3) {
                row.add(note(x, 1, -1, 1));
                row.add(note(x, 1, 1, 1));
            }
        }
        row.add(note(.58f, 1, -1, 2));
        row.add(note(.65f, 1, -1, 1));
        row.add(note(.80f, 1, -1, 1));
        var upper = new ScoreRestEvent(0, .5f, .6f, .05f, 1, 2, 1.5, ScoreRestEvent.Kind.LITERAL);
        var lower = new ScoreRestEvent(0, .5f, .8f, .05f, 1, 2, .25, ScoreRestEvent.Kind.LITERAL);
        var plan = CompoundStemClock.resolve(row, List.of(lower, upper), 2);
        assertNotNull(plan);
        assertEquals(1.75, plan.get(row.get(row.size() - 3)).onset(), 0);
        assertNull(CompoundStemClock.resolve(row, List.of(upper), 2));
        assertNull(CompoundStemClock.resolve(row, List.of(upper, lower), 3));
    }

    @Test public void aMarginRestMustHaveExactlyOneAvailableStaff() {
        var row = example();
        var treble = new ScoreRestEvent(0, .04f, .5f, .05f, 0, 2, .5, ScoreRestEvent.Kind.LITERAL);
        var bass = new ScoreRestEvent(0, .04f, .501f, .05f, 1, 2, .5, ScoreRestEvent.Kind.LITERAL);
        assertNull(CompoundStemClock.resolve(row, List.of(treble, bass), 4));
        row.remove(3);
        row.set(2, row.get(2).withBoundaryTies(8));
        var plan = CompoundStemClock.resolve(row, List.of(treble, bass), 4);
        assertNotNull(plan);
        assertEquals(8, row.get(2).boundaryTies());
        assertEquals(1.5, plan.get(row.get(2)).duration(), 0);
        assertNotNull(CompoundStemClock.resolve(row, List.of(bass, treble), 4));
        var independent = new ScoreRestEvent(0, .04f, .7f, .05f, 1, 2, .5, ScoreRestEvent.Kind.LITERAL);
        assertNull(CompoundStemClock.resolve(row, List.of(treble, independent), 4));
    }
}
