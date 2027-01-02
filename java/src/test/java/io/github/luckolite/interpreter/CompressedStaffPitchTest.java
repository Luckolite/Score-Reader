// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import static org.junit.Assert.*;
import java.util.List;
import org.junit.Test;

public class CompressedStaffPitchTest {
    private final MeasureRegion measure = new MeasureRegion(.1f, .9f, .2f, .8f);
    private final OmrScoreInterpreter.Staff staff = new OmrScoreInterpreter.Staff(102, 134, 8);

    private SelectedMeasureOrigins.PhysicalMember frame() {
        var frame = new SelectedMeasureOrigins.PhysicalMember(new Object(),
                new int[]{84, 96, 108, 120, 132}, 12, 20, 340, 0, null);
        frame.resolvedRegions.put(measure, true);
        return frame;
    }

    @Test public void singleCompressedCandidate() {
        var frame = frame();
        assertSame(frame, select(List.of(staff), List.of(List.of(frame))));
    }
    @Test public void duplicateOwnerIsAmbiguous() {
        var second = new OmrScoreInterpreter.Staff(99, 131, 8);
        assertNull(select(List.of(staff, second), List.of(List.of(frame()))));
    }
    @Test public void twoPhysicalCandidatesAreAmbiguous() {
        assertNull(select(List.of(staff), List.of(List.of(frame()), List.of(frame()))));
    }
    @Test public void pairedSystemsStaySeparate() {
        assertNull(select(List.of(staff), List.of(List.of(frame(), frame()))));
    }
    @Test public void unresolvedPhysicalFramesCannotSupplyPitch() {
        var frame = frame();
        frame.resolvedRegions.clear();
        assertNull(select(List.of(staff), List.of(List.of(frame))));
    }
    @Test public void ordinaryRuleSpacingIsUnaffected() {
        staff.pitchGap = 12;
        assertNull(select(List.of(staff), List.of(List.of(frame()))));
    }
    @Test public void unrelatedAndUnruledFramesAreIgnored() {
        staff.pitchBottom = 170;
        assertNull(select(List.of(staff), List.of(List.of(frame()))));
    }

    private SelectedMeasureOrigins.PhysicalMember select(List<OmrScoreInterpreter.Staff> decoded,
            List<List<SelectedMeasureOrigins.PhysicalMember>> physical) {
        return RegionalPitchFrames.compressedOrigin(staff, decoded, physical, 360);
    }
}
