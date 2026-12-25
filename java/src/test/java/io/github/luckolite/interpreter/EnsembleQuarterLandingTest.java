package io.github.luckolite.interpreter;

import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import org.junit.Test;
import static org.junit.Assert.*;

public class EnsembleQuarterLandingTest {
    private static ScoreNoteEvent quarter(int part, int step, float position) {
        return new ScoreNoteEvent(1, position, step, part, 4, .2f + part*.17f,
                false, 0, 0, ScoreNoteEvent.ACCIDENTAL_FROM_KEY, 1);
    }

    private static List<ScoreNoteEvent> ensemble() {
        var notes = new ArrayList<ScoreNoteEvent>();
        for (int part = 0; part < 4; part++) {
            notes.add(quarter(part, 2, .61f+part*.018f));
            notes.add(quarter(part, 3, .82f+part*.018f));
        }
        notes.add(quarter(0, 4, .62f));
        notes.add(quarter(0, 5, .83f));
        return notes;
    }

    @Test public void repeatedDyadsAndSeparatePartsCloseTogether() {
        var notes = ensemble();
        var out = new IdentityHashMap<ScoreNoteEvent, GrandStaffPulseClock.Placement>();
        assertTrue(GrandStaffPulseClock.quarterLanding(notes, out));
        for (var n : notes) {
            assertEquals(n.positionInMeasure() < .7f ? 2 : 3, out.get(n).onset(), 0);
            assertEquals(1, out.get(n).duration(), 0);
        }
    }

    @Test public void incompletePartDoesNotReceiveForcedLanding() {
        var notes = ensemble();
        var out = new IdentityHashMap<ScoreNoteEvent, GrandStaffPulseClock.Placement>();
        notes.set(6, quarter(3, 2, .63f).withBeamAndStem(1, 1, 0));
        assertTrue(GrandStaffPulseClock.quarterLanding(notes, out));
        assertFalse(out.containsKey(notes.get(6)));
        assertFalse(out.containsKey(notes.get(7)));
    }

    @Test public void rejectsOffsetsBeamsAndPriorOwnersAtomically() {
        var notes = ensemble();
        var out = new IdentityHashMap<ScoreNoteEvent, GrandStaffPulseClock.Placement>();
        notes.set(7, quarter(3, 2, .65f));
        assertFalse(GrandStaffPulseClock.quarterLanding(notes, out));
        notes.set(7, quarter(3, 2, .85f).withBeamAndStem(1, 1, 0));
        assertFalse(GrandStaffPulseClock.quarterLanding(notes, out));
        notes = ensemble();
        notes.set(8, quarter(0, 2, .18f));
        assertFalse(GrandStaffPulseClock.quarterLanding(notes, out));
        assertTrue(out.isEmpty());
        notes = ensemble();
        out.put(notes.get(1), new GrandStaffPulseClock.Placement(1, 2, 4));
        assertFalse(GrandStaffPulseClock.quarterLanding(notes, out));
        assertEquals(1, out.size());
    }
}
