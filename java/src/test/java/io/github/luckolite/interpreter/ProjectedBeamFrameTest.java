// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.List;
import org.junit.Test;
import static org.junit.Assert.*;

public class ProjectedBeamFrameTest {
    private static final int W = 400;
    private final OmrScoreInterpreter.Staff staff = new OmrScoreInterpreter.Staff(100, 140, 10);
    private final StaffPitchTrack track = new StaffPitchTrack(List.of(
            new float[]{100, 120, 11}, new float[]{250, 90, 11}));
    private final SelectedMeasureOrigins.PhysicalMember row = new SelectedMeasureOrigins.PhysicalMember(
            this, null, 10, 50, 350, 0, track);

    public ProjectedBeamFrameTest() {
        row.continuationStart = 210;
        row.continuationEnd = 340;
        staff.provedContinuation = row;
        staff.pitchTrack = StaffPitchTrack.linear(W, 140, 10, 0);
        staff.verifiedSuffix = new SelectedMeasureOrigins.RegisteredPitch(track,
                List.of(new SelectedMeasureOrigins.StaffSpan(110, 250)));
    }

    @Test public void rhythmKeepsProjectedRulesWhenNominalTrackDrifts() {
        var actual = OmrScoreInterpreter.beamStaffFrame(staff, track.at(150), W, 150);
        assertSame(track, actual.pitchTrack);
        assertEquals(110, actual.bottom, .01f);
        assertEquals(11, actual.gap, .01f);
        assertEquals(140, staff.bottom, .01f);
    }

    @Test public void rejectsUnmeasuredAndIncompatibleFrames() {
        assertSame(staff, OmrScoreInterpreter.beamStaffFrame(staff, track.at(100), W, 100));
        assertSame(staff, OmrScoreInterpreter.beamStaffFrame(staff, track.at(230), W, 230));
        assertSame(staff, OmrScoreInterpreter.beamStaffFrame(staff, track.at(170), W, 150));
        staff.count = 2;
        assertSame(staff, OmrScoreInterpreter.beamStaffFrame(staff, track.at(150), W, 150));
    }

    @Test public void preservesCloseNominalTrack() {
        staff.pitchTrack = StaffPitchTrack.linear(W, 115, 10, 0);
        assertSame(staff, OmrScoreInterpreter.beamStaffFrame(staff, track.at(150), W, 150));
    }
}
