// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import static org.junit.Assert.*;
import java.util.ArrayList;
import java.util.HashMap;
import org.junit.Test;

public class EnsembleClosingPulseTest {
    private static ScoreNoteEvent head(int staff, float x, int beams, float base, int dots) {
        return new ScoreNoteEvent(0, x, 2, staff, 4, .2f * (staff + 1), false, dots, beams,
                ScoreNoteEvent.ACCIDENTAL_FROM_KEY, base).withStemDirection(1);
    }

    @Test public void independentEndingsResolveOneShortFlagAndOneOverflow() {
        var row = new ArrayList<ScoreNoteEvent>();
        var rests = new ArrayList<ScoreRestEvent>();
        for (int staff = 0; staff < 4; staff++) {
            row.add(head(staff, .05f, 0, 1, 1));
            if (staff == 3) {
                row.add(head(staff, .35f, 0, 1, 0));
                row.add(head(staff, .49f, 1, 0, 1));
                row.add(head(staff, .64f, 0, 2, 1));
            } else {
                row.add(head(staff, .35f, 0, 2, 1));
                row.add(head(staff, .81f, staff == 0 ? 1 : 0, staff == 0 ? 0 : 1, 0));
                rests.add(new ScoreRestEvent(0, .94f, .2f * (staff + 1), .04f, staff, 4, .5,
                        ScoreRestEvent.Kind.LITERAL));
            }
        }
        var out = new HashMap<ScoreNoteEvent, GrandStaffPulseClock.Placement>();
        EnsemblePhrasePulse.compound(row, rests, 4, out);
        assertEquals(2, out.size());
        assertEquals(new GrandStaffPulseClock.Placement(4.5, 1, 6), out.get(row.get(2)));
        assertEquals(new GrandStaffPulseClock.Placement(2.5, .5, 6), out.get(row.get(11)));
        out.clear();
        rests.remove(2);
        EnsemblePhrasePulse.compound(row, rests, 4, out);
        assertTrue(out.isEmpty());
    }

    @Test public void aSingleCompleteVoiceRequiresThreePrintedRestEndings() {
        var notes = new ArrayList<ScoreNoteEvent>();
        var rests = new ArrayList<ScoreRestEvent>();
        for (int i = 0; i < 3; i++) {
            notes.add(head(i, .05f, 0, 1, 1));
            notes.add(head(i, .35f, 0, 2, 1));
            notes.add(head(i, .81f, i == 0 ? 0 : 1, i == 0 ? 1 : 0, 0).withFollowingRest(.5f));
            rests.add(new ScoreRestEvent(0, .94f, .2f * (i + 1), .04f, i, 4, .5));
        }
        var out = new HashMap<ScoreNoteEvent, GrandStaffPulseClock.Placement>();
        EnsemblePhrasePulse.compound(notes, rests, 4, out);
        assertEquals(2, out.size());
        assertEquals(new GrandStaffPulseClock.Placement(4.5, 1, 6), out.get(notes.get(5)));
        out.clear();
        rests.set(2, new ScoreRestEvent(0, .88f, .6f, .04f, 2, 4, .5));
        EnsemblePhrasePulse.compound(notes, rests, 4, out);
        assertTrue(out.isEmpty());
        rests.remove(2);
        EnsemblePhrasePulse.compound(notes, rests, 4, out);
        assertTrue(out.isEmpty());
    }

    @Test public void repeatedColumnsLeaveNoSpaceForAnExtraLeadingRest() {
        for (int variant = 0; variant < 5; variant++) {
            var row = new ArrayList<ScoreNoteEvent>();
            for (int i = 0; i < 8; i++) {
                float x = .14f + .115f * i;
                row.add(head(0, x, i % 2 + 1, 0, 0));
                if (i < 5) row.add(head(1, x + (variant == 1 && i == 1 ? .05f : 0),
                        i == 2 ? 2 : 1, 0, 0).withFollowingRest(i == 4 && variant != 2 ? .5f : 0));
            }
            var rests = new ArrayList<ScoreRestEvent>();
            rests.add(new ScoreRestEvent(0, .715f, .4f, .03f, 1, 4, .5));
            if (variant != 3) rests.add(new ScoreRestEvent(0, .83f, .4f, .05f, 1, 4, 1));
            if (variant == 4) rests.add(new ScoreRestEvent(0, .03f, .4f, .03f, 1, 4, .5));
            var out = new java.util.IdentityHashMap<ScoreNoteEvent, GrandStaffPulseClock.Placement>();
            EnsemblePhrasePulse.place(row, rests, out);
            if (variant == 0) {
                assertEquals(5, out.size());
                for (int i = 0; i < 5; i++) assertEquals(i * .5, out.get(row.get(2*i+1)).onset(), 0);
            } else assertTrue(out.isEmpty());
        }
    }
}
