// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import org.junit.Test;
import static org.junit.Assert.*;

public class PartialQuarterColumnsTest {
    private static ScoreNoteEvent quarter(int part, float x, int step) {
        return new ScoreNoteEvent(0, x, step, part, 4, .1f + .2f*part, false, 0, 0, 2, 1)
                .withStemDirection(1);
    }

    private static List<ScoreNoteEvent> parts() {
        var row = new ArrayList<ScoreNoteEvent>();
        for (int i = 0; i < 3; i++) {
            row.add(quarter(i,.12f,2));
            row.add(quarter(i,.42f,3));
            row.add(quarter(i,.72f,4));
        }
        row.add(quarter(3,.36f,4));
        row.add(quarter(3,.36f,6).withStemDirection(-1));
        row.add(quarter(3,.72f,4));
        return row;
    }

    @Test public void displacedChordUsesClosedNeighboringLines() {
        var row = parts();
        var out = new IdentityHashMap<ScoreNoteEvent,GrandStaffPulseClock.Placement>();
        EnsemblePhrasePulse.quarterColumns(row,List.of(),3,out);
        assertEquals(3,out.size());
        assertEquals(1,out.get(row.get(9)).onset(),0);
        assertEquals(1,out.get(row.get(10)).onset(),0);
        assertEquals(2,out.get(row.get(11)).onset(),0);
    }

    @Test public void rejectSeparateAttacksOrAnExplicitRestInThePart() {
        var row = parts();
        var out = new IdentityHashMap<ScoreNoteEvent,GrandStaffPulseClock.Placement>();
        EnsemblePhrasePulse.quarterColumns(row,List.of(new ScoreRestEvent(0,.1f,.7f,.1f,3,4,.5)),3,out);
        assertTrue(out.isEmpty());
        row.add(quarter(3,.46f,8));
        EnsemblePhrasePulse.quarterColumns(row,List.of(),3,out);
        assertTrue(out.isEmpty());
    }

    @Test public void heldPartMayConfirmButCannotMove() {
        var row = new ArrayList<ScoreNoteEvent>();
        for (int i = 0; i < 3; i++) row.add(quarter(0,.13f+.24f*i,6));
        row.add(quarter(1,.13f,1).withBeamDotsAndStem(0,1,1,2));
        row.add(quarter(1,.85f,2));
        for (int i = 1; i < 4; i++) row.add(quarter(3,.13f+.24f*i,5));
        var out = new IdentityHashMap<ScoreNoteEvent,GrandStaffPulseClock.Placement>();
        EnsemblePhrasePulse.quarterColumns(row,List.of(),4,out);
        assertEquals(3,out.size());
        assertEquals(3,out.get(row.get(7)).onset(),0);
        row.remove(3);
        out.clear();
        EnsemblePhrasePulse.quarterColumns(row,List.of(),4,out);
        assertTrue(out.isEmpty());
    }
}
