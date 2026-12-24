// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertSame;

import io.github.luckolite.interpreter.ScoreBeamSource.*;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import org.junit.Test;

public class QuarterDivisionTest {
    private static ScoreNoteEvent note(float x, int hand, int direction, int step, boolean flag) {
        return new ScoreNoteEvent(0, x, step, hand, 2, .3f + hand * .4f, false,
                0, flag ? 1 : 0, ScoreNoteEvent.ACCIDENTAL_FROM_KEY, flag ? 0 : 1)
                .withStemDirection(direction);
    }

    private static ScorePageInterpretation bar(int guide, float center, boolean shortLast) {
        var notes = new ArrayList<ScoreNoteEvent>();
        var origins = new ArrayList<Optional<Anchor>>();
        var columns = new ArrayList<Column>();
        for (float x : new float[]{.08f, center, .38f}) {
            var members = new ArrayList<Anchor>();
            for (int step : new int[]{5, 7}) {
                var id = new Anchor(0, notes.size());
                members.add(id);
                origins.add(Optional.of(id));
                notes.add(note(x, 0, 1, step, true));
            }
            columns.add(new Column(members));
        }
        notes.add(note(.53f, 0, 1, 4, shortLast));
        notes.add(note(.08f, guide, -1, 0, false));
        notes.add(note(.53f, guide, -1, 1, false));
        while (origins.size() < notes.size()) origins.add(Optional.empty());
        var group = new Group("pulse", columns, List.of(1, 1), List.of());
        return new ScorePageInterpretation(List.of(new MeasureRegion(0, 1, 0, 1)), notes)
                .withMeterChanges(List.of(new ScoreMeterChange(0, 2, 4)))
                .withBeamSource(new ScoreBeamSource(List.of(group), List.of(), origins));
    }

    @Test public void sharedStaffOrOtherHandCanEstablishTheQuarter() {
        for (int guide = 0; guide < 2; guide++) {
            var original = bar(guide, .23f, false);
            var revised = PairedWrittenTriplets.apply(original, null);
            for (int i = 0; i < 6; i++) {
                assertEquals(3, revised.notes().get(i).tupletDivisor());
                assertEquals(2, revised.notes().get(i).tupletNormalNotes());
            }
            assertEquals(1, revised.notes().get(6).tupletDivisor());
            assertSame(revised, PairedWrittenTriplets.apply(revised, null));
        }
    }

    @Test public void alreadyClosedOrUnevenRunStaysStraight() {
        for (var s : List.of(bar(0, .23f, true), bar(1, .17f, false)))
            assertSame(s, PairedWrittenTriplets.apply(s, null));
    }
}
