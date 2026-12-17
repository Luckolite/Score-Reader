// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import static org.junit.Assert.*;

import java.util.ArrayList;
import java.util.List;
import org.junit.Test;

public final class RecurringSubdivisionMeterTest {
    private static ScoreNoteEvent note(int m, int staff, int index, int columns, int beams, float offset) {
        return new ScoreNoteEvent(m, (index + .5f + offset) / columns, index % 5, staff, 2,
                .1f + .45f * (m / 2) + .15f * staff, false, 0, beams, 2, 0, 1, 0, 0,
                staff == 0 ? 30 : 18, false, 0, false, 0, 0, 1, staff == 0 ? 1 : -1,
                ScoreNoteEvent.Kind.PITCHED, ScoreNoteEvent.VisualSize.FULL);
    }

    private static ScorePageInterpretation page(int units, int beams, int paired, float offset, int alternate) {
        var bars = new ArrayList<MeasureRegion>();
        var notes = new ArrayList<ScoreNoteEvent>();
        for (int m = 0; m < 4; m++) {
            float top = .45f * (m / 2);
            float left = .48f * (m % 2);
            bars.add(new MeasureRegion(left, left + .46f, top, top + .36f));
            int count = 2 * (m == 3 ? alternate : units);
            for (int i = 0; i < count; i++) {
                notes.add(note(m, 1, i, count, beams, 0));
                if (m < paired && i % 2 == 0) notes.add(note(m, 0, i, count, beams - 1, offset));
            }
        }
        return new ScorePageInterpretation(bars, notes, 0, List.of(), List.of(), List.of(), List.of());
    }

    @Test public void varyingBarLengthsAndSubdivisionsKeepTheSamePrintedNotes() {
        for (int units : new int[] {5, 7, 9, 11}) {
            for (int beams : new int[] {2, 3}) {
                var source = page(units, beams, 4, 0, units);
                var fixed = GrandStaffPulseClock.reconcile(source, 0, new ScoreMeterChange(0, 4, 4));
                assertEquals(List.of(new ScoreMeterChange(0, units, 2 << beams)), fixed.meterChanges());
                assertEquals(source.notes(), fixed.notes());
                assertEquals(source.measures(), fixed.measures());
            }
        }
    }

    @Test public void contradictorySpansMissingPartnersAndDisplacedHandsCannotSetMeter() {
        for (var p : List.of(page(9, 3, 4, 0, 7), page(9, 3, 1, 0, 9),
                page(9, 3, 4, .8f, 9), page(8, 2, 4, 0, 8)))
            assertTrue(GrandStaffPulseClock.reconcile(p, 0, null).meterChanges().isEmpty());
    }

    @Test public void preservesPrintedAndInheritedTimeSignatures() {
        var p = page(9, 3, 4, 0, 9);
        var printed = p.withMeterChanges(List.of(new ScoreMeterChange(0, 4, 4)));
        assertSame(printed, GrandStaffPulseClock.reconcile(printed, 0, null));
        assertSame(p, GrandStaffPulseClock.reconcile(p, 1, null));
        assertSame(p, GrandStaffPulseClock.reconcile(p, 0, new ScoreMeterChange(0, 3, 4)));
    }
}
