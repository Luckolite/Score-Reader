// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.List;
import org.junit.Test;
import static org.junit.Assert.*;

public class DisplacedRestPairTest {
    private final MeasureRegion bar = new MeasureRegion(.2f, .6f, .3f, .7f);
    private final StaffPitchTrack track = new StaffPitchTrack(List.of(
            new float[]{40, 150, 10}, new float[]{140, 130, 10}));
    private final SelectedMeasureOrigins.PhysicalMember row = new SelectedMeasureOrigins.PhysicalMember(
            this, null, 10, 30, 160, 0, track);

    public DisplacedRestPairTest() {
        row.verifiedSuffix = new SelectedMeasureOrigins.RegisteredPitch(track,
                List.of(new SelectedMeasureOrigins.StaffSpan(35, 130)));
        row.resolvedRegions.put(bar, true);
        row.continuationStart = 130;
    }

    @Test public void requiresTheEntireMeasuredBarAndItsPhysicalOwner() {
        assertTrue(OmrScoreInterpreter.displacedRestBar(row, bar, 105, 127, 200, 220));
        var alias = new MeasureRegion(.2f, .6f, .3f, .7f);
        assertFalse(OmrScoreInterpreter.displacedRestBar(row, alias, 105, 127, 200, 220));
        row.verifiedSuffix = new SelectedMeasureOrigins.RegisteredPitch(track,
                List.of(new SelectedMeasureOrigins.StaffSpan(55, 130)));
        assertFalse(OmrScoreInterpreter.displacedRestBar(row, bar, 105, 127, 200, 220));
    }

    @Test public void rejectsOtherRowsAndNonterminalContours() {
        assertFalse(OmrScoreInterpreter.displacedRestBar(row, bar, 105, 100, 200, 220));
        assertFalse(OmrScoreInterpreter.displacedRestBar(row, bar, 105, 155, 200, 220));
        assertFalse(OmrScoreInterpreter.displacedRestBar(row, bar, 80, 132, 200, 220));
        row.continuationStart = 100;
        assertFalse(OmrScoreInterpreter.displacedRestBar(row, bar, 105, 127, 200, 220));
    }
}
