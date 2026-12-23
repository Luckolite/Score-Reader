// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import org.junit.Test;
import static org.junit.Assert.*;

public class IndependentStemLinesTest {
    private static ScoreNoteEvent note(float x, int stem, boolean eighth) {
        return new ScoreNoteEvent(0, x, stem > 0 ? 6 : 1, 0, 2, .3f, false,
                0, eighth ? 1 : 0, ScoreNoteEvent.ACCIDENTAL_FROM_KEY,
                eighth ? 0 : 1).withStemDirection(stem);
    }

    private static List<ScoreNoteEvent> line() {
        return new ArrayList<>(List.of(note(.05f,-1,false), note(.15f,1,true),
                note(.25f,1,true), note(.25f,-1,false), note(.35f,1,true),
                note(.55f,-1,false), note(.55f,1,false), note(.8f,1,false), note(.8f,-1,false)));
    }

    private static ScoreRestEvent rest(float x) {
        return new ScoreRestEvent(0, x, .2f, .05f, 0, 2, .5);
    }

    @Test public void displacedRestDoesNotShortenTheOppositeVoice() {
        for (float x : new float[]{.048f,.052f}) {
            var row = line();
            var out = new IdentityHashMap<ScoreNoteEvent, GrandStaffPulseClock.Placement>();
            IndependentStemLines.place(row, List.of(rest(x)), 4, out);
            assertEquals(row.size(), out.size());
            assertEquals(1, out.get(row.get(0)).duration(), 0);
            assertEquals(.5, out.get(row.get(1)).onset(), 0);
            assertEquals(2, out.get(row.get(5)).onset(), 0);
        }
    }

    @Test public void unclosedAndAmbiguousLinesDoNotChange() {
        var row = line();
        var out = new IdentityHashMap<ScoreNoteEvent, GrandStaffPulseClock.Placement>();
        IndependentStemLines.place(row, List.of(rest(.05f)), 3, out);
        assertTrue(out.isEmpty());
        IndependentStemLines.place(row, List.of(rest(.18f)), 4, out);
        assertTrue(out.isEmpty());
        row.set(2, note(.25f,-1,true));
        IndependentStemLines.place(row, List.of(rest(.05f)), 4, out);
        assertTrue(out.isEmpty());
    }
}
