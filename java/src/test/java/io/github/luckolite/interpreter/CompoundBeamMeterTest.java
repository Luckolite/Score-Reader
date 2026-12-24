// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import static org.junit.Assert.assertEquals;

import java.util.*;
import org.junit.Test;

public final class CompoundBeamMeterTest {
    private static ScoreNoteEvent eighth(int m, int staff, int column) {
        return new ScoreNoteEvent(m, .08f + .15f * column, 4, staff, 2, staff == 0 ? .3f : .7f,
                false, 0, 1, 2, 0, 1, 0, 0, staff == 0 ? 30 : 18, false,
                0, false, 0, 0, 1, staff == 0 ? 1 : -1, ScoreNoteEvent.Kind.PITCHED,
                ScoreNoteEvent.VisualSize.FULL);
    }

    private static ScorePageInterpretation excerpt(int groupedBars, boolean crossMiddle) {
        var notes = new ArrayList<ScoreNoteEvent>();
        var bars = new ArrayList<MeasureRegion>();
        var beams = new ArrayList<ScoreBeamSource.Group>();
        for (int m = 0; m < 2; m++) {
            bars.add(new MeasureRegion(.45f * m, .45f * m + .4f, 0, 1));
            for (int staff = 0; staff < 2; staff++) {
                var columns = new ArrayList<ScoreBeamSource.Column>();
                for (int i = 0; i < 6; i++) {
                    var anchor = new ScoreBeamSource.Anchor(0, notes.size());
                    columns.add(new ScoreBeamSource.Column(List.of(anchor)));
                    notes.add(eighth(m, staff, i));
                }
                int group = staff == 0 ? 3 : 2;
                if (staff == 0 ? m >= groupedBars : !crossMiddle) continue;
                for (int i = 0; i < 6; i += group)
                    beams.add(new ScoreBeamSource.Group("b" + m + staff + i,
                            columns.subList(i, i + group), Collections.nCopies(group - 1, 1), List.of()));
            }
        }
        return new ScorePageInterpretation(bars, notes, 0, List.of(), List.of(), List.of(), List.of())
                .withBeamSource(ScoreBeamSource.capture(0, notes.size(), beams, List.of()));
    }

    @Test public void recurringBeamedGroupsRevealCompoundPulse() {
        var page = excerpt(2, false);
        var fixed = GrandStaffPulseClock.reconcile(page, 0, null);
        assertEquals(List.of(new ScoreMeterChange(0, 6, 8)), fixed.meterChanges());
        assertEquals(page.notes(), fixed.notes());
        assertEquals(page.beamSource(), fixed.beamSource());
    }

    @Test public void oneGroupPairOrContradictoryBeamsDoNotProveCompoundMeter() {
        for (var page : List.of(excerpt(1, false), excerpt(2, true), excerpt(0, true)))
            assertEquals(List.of(new ScoreMeterChange(0, 3, 4)),
                    GrandStaffPulseClock.reconcile(page, 0, null).meterChanges());
    }

    @Test public void onlyAnInferredSpanCanYieldToCompoundGrouping() {
        var fallback = new ScoreMeterChange(0, 3, 4);
        var changes = List.of(fallback);
        var page = excerpt(2, false).withMeterChanges(changes);
        assertEquals(List.of(new ScoreMeterChange(0, 6, 8)),
                GrandStaffPulseClock.reconcile(page, 0, null, fallback).meterChanges());
        assertEquals(changes, GrandStaffPulseClock.reconcile(page, 0, null,
                new ScoreMeterChange(0, 3, 4)).meterChanges());
        assertEquals(changes, GrandStaffPulseClock.reconcile(
                excerpt(2, true).withMeterChanges(changes), 0, null, fallback).meterChanges());
    }

    @Test public void explicitOrInheritedMeterTakesPriority() {
        var page = excerpt(2, false);
        var simple = new ScoreMeterChange(0, 3, 4);
        var printed = page.withMeterChanges(List.of(simple));
        assertEquals(printed.meterChanges(), GrandStaffPulseClock.reconcile(printed, 0, null).meterChanges());
        assertEquals(page.meterChanges(), GrandStaffPulseClock.reconcile(page, 0, simple).meterChanges());
        assertEquals(page.meterChanges(), GrandStaffPulseClock.reconcile(page, 1, null).meterChanges());
    }
}
