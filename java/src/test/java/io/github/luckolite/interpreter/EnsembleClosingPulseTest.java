// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import static org.junit.Assert.*;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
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

    @Test public void missingRestMustNotEraseASixteenthPairOrPrintedSecondaryBeam() {
        for (int variant = 0; variant < 6; variant++) {
            var notes = new ArrayList<ScoreNoteEvent>();
            for (int i = 0; i < 8; i++) {
                float x = .05f + .12f * i;
                notes.add(head(0, x - (i == 4 ? .029f : 0), 1, 0, 0));
                if (i < 5) notes.add(head(1, x - (i == 4 ? .05f : 0),
                        i == 3 || variant == 0 && i == 4 ? 2 : 1, 0, 0)
                        .withFollowingRest(i == 4 ? .5f : 0));
            }
            var rests = List.of(new ScoreRestEvent(0, .65f, .4f, .02f, 1, 4, .5),
                    new ScoreRestEvent(0, .77f, .4f, .02f, 1, 4, 1));
            var page = new ScorePageInterpretation(List.of(new MeasureRegion(0, 1, 0, 1)), notes)
                    .withRests(rests).withMeterChanges(List.of(new ScoreMeterChange(0, 4, 4)));
            if (variant != 0) {
                int first = variant == 4 ? 6 : 7;
                var group = new ScoreBeamSource.Group("beam", List.of(
                        new ScoreBeamSource.Column(List.of(new ScoreBeamSource.Anchor(0, first))),
                        new ScoreBeamSource.Column(List.of(new ScoreBeamSource.Anchor(0, first + 2)))),
                        List.of(variant == 1 || variant >= 4 ? 3 : 1),
                        variant == 2 ? List.of(new ScoreBeamSource.Hook(
                                0, 2, ScoreBeamSource.Direction.FORWARD)) : List.of());
                var beams = ScoreBeamSource.capture(0, notes.size(), List.of(group), List.of());
                if (variant == 5) beams = beams.edited(List.of(0, 1, 2, 3, 4, 5, 7, 7, 9, 9, 10, 11, 12));
                page = page.withBeamSource(beams);
            }
            try (var ignored = ScoreNoteTiming.beginTimingSession(page)) {
                assertEquals(variant == 3 || variant == 4 ? .5 : .25,
                        ScoreNoteTiming.resolvedWrittenDurationBeats(notes.get(7), notes, 4), 0);
            }
        }
    }
}
