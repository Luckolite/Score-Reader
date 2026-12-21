// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import static org.junit.Assert.*;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import org.junit.Test;

public class BeamVoiceMeterEvidenceTest {
    @Test public void independentSourceVoicesAndLiteralOpeningRestCorroborateOmittedTripleMeter() {
        var input = page(true, true, true);
        var result = BeamVoiceMeterEvidence.apply(input, 0, 1200, 300);
        assertEquals(List.of(new ScoreMeterChange(0, 3, 4)), result.meterChanges());
    }

    @Test public void insufficientSourceBarsOrOneStaffCannotAuthorizeMeter() {
        for (var input : List.of(page(false, true, true), page(true, false, true),
                page(true, true, false)))
            assertSame(input, BeamVoiceMeterEvidence.apply(input, 0, 1200, 300));
        var later = page(true, true, true);
        assertSame(later, BeamVoiceMeterEvidence.apply(later, 1, 1200, 300));
    }

    private static ScorePageInterpretation page(boolean thirdGroup, boolean bothStaves, boolean literalRest) {
        var bars = List.of(new MeasureRegion(.02f,.24f,.1f,.9f), new MeasureRegion(.25f,.49f,.1f,.9f),
                new MeasureRegion(.50f,.74f,.1f,.9f), new MeasureRegion(.75f,.97f,.1f,.9f));
        var notes = new ArrayList<ScoreNoteEvent>();
        var groups = new ArrayList<ScoreBeamSource.Group>();
        for (int bar : new int[]{0, 2, 3}) {
            int staff = bar == 0 && bothStaves ? 1 : 0;
            int count = bar == 3 ? 5 : 6;
            var columns = new ArrayList<ScoreBeamSource.Column>();
            for (int i = 0; i < count; i++) {
                float x = bar == 3 ? .25f + .16f * i : .14f + .15f * i;
                if (bar != 3 || i > 0) columns.add(new ScoreBeamSource.Column(
                        List.of(new ScoreBeamSource.Anchor(0, notes.size()))));
                var note = new ScoreNoteEvent(bar, x, 4, staff, 2, staff == 0 ? .3f : .65f,
                        false, 0, 1, ScoreNoteEvent.ACCIDENTAL_FROM_KEY, 0).withStemDirection(1);
                if (bar == 3 && i == 0) note = note.withLeadingRest(.5f);
                notes.add(note);
            }
            if (bar != 3 || thirdGroup) groups.add(new ScoreBeamSource.Group("voice-" + bar, columns,
                    Collections.nCopies(columns.size() - 1, 1), List.of()));
        }
        var result = new ScorePageInterpretation(bars, notes).withBeamSource(
                ScoreBeamSource.capture(0, notes.size(), groups, List.of()));
        return literalRest ? result.withRests(List.of(new ScoreRestEvent(3,.1f,.3f,.04f,0,2,.5))) : result;
    }
}
