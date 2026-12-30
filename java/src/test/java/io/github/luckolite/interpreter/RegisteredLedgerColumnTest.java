// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.List;
import org.junit.Test;
import static org.junit.Assert.*;

public class RegisteredLedgerColumnTest {
    private final MeasureRegion bar = new MeasureRegion(.25f, .75f, .6f, .9f);
    private SelectedMeasureOrigins.RegisteredPitch track(int right, float endFloor, float gap) {
        return new SelectedMeasureOrigins.RegisteredPitch(new StaffPitchTrack(List.of(
                new float[]{60, 170, 10}, new float[]{150, 150, 10},
                new float[]{right, endFloor, gap}, new float[]{280, 120, 10})),
                List.of(new SelectedMeasureOrigins.StaffSpan(60, 150),
                        new SelectedMeasureOrigins.StaffSpan(right, 280)));
    }

    @Test public void sameBarHasTwoMeasuredSides() {
        var pitch = track(200, 140, 10);
        for (int x : new int[]{158, 192, 230})
            assertTrue(OmrScoreInterpreter.shortRegisteredBreak(pitch, bar, 400, x));
    }

    @Test public void rejectsLongHolesAndDiscontinuousRules() {
        assertFalse(OmrScoreInterpreter.shortRegisteredBreak(track(210, 140, 10), bar, 400, 160));
        assertFalse(OmrScoreInterpreter.shortRegisteredBreak(track(200, 120, 10), bar, 400, 160));
        assertFalse(OmrScoreInterpreter.shortRegisteredBreak(track(200, 140, 12), bar, 400, 160));
    }

    @Test public void requiresBoundariesWithinTheSameMeasure() {
        var pitch = track(200, 140, 10);
        var other = new MeasureRegion(.4f, .75f, .6f, .9f);
        assertFalse(OmrScoreInterpreter.shortRegisteredBreak(pitch, other, 400, 170));
        assertFalse(OmrScoreInterpreter.shortRegisteredBreak(pitch, bar, 400, 290));
    }
}
