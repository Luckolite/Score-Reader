// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.List;
import org.junit.Test;
import static org.junit.Assert.*;

public class ProjectedLeadPitchTest {
    private final MeasureRegion bar = new MeasureRegion(.3f, .7f, .5f, .7f);
    private final StaffPitchTrack track = new StaffPitchTrack(List.of(
            new float[]{75, 125, 10}, new float[]{175, 105, 10}));
    private final SelectedMeasureOrigins.PhysicalMember row = new SelectedMeasureOrigins.PhysicalMember(
            this, null, 10, 50, 190, 0, track);

    public ProjectedLeadPitchTest() {
        row.continuationStart = 150;
        row.continuationEnd = 175;
        row.continuationOwnsStaff = true;
        row.verifiedSuffix = new SelectedMeasureOrigins.RegisteredPitch(track,
                List.of(new SelectedMeasureOrigins.StaffSpan(80, 155)));
        row.resolvedRegions.put(bar, true);
    }

    @Test public void displacedLeadKeepsMeasuredPitchThroughLowerLedger() {
        for (int x : new int[]{85, 110, 125, 135}) {
            float floor = 140 - x * .2f;
            for (int step : new int[]{-2, 2, 3, 8})
                assertArrayEquals(new float[]{floor, 10}, RegionalPitchFrames.projectedLeadPitch(
                        row, bar, x, floor - step * 5, 150), .01f);
        }
    }

    @Test public void respectsOwnershipSpanAndDivider() {
        var copy = new MeasureRegion(.3f, .7f, .5f, .7f);
        assertNull(RegionalPitchFrames.projectedLeadPitch(row, copy, 125, 105, 150));
        assertNull(RegionalPitchFrames.projectedLeadPitch(row, bar, 75, 115, 150));
        assertNull(RegionalPitchFrames.projectedLeadPitch(row, bar, 150, 100, 150));
        row.continuationEnd = -1;
        assertNull(RegionalPitchFrames.projectedLeadPitch(row, bar, 125, 105, 150));
    }

    @Test public void rejectsAmbiguousDistantOrAlreadyAlignedReads() {
        assertNull(RegionalPitchFrames.projectedLeadPitch(row, bar, 125, 107.5f, 150));
        assertNull(RegionalPitchFrames.projectedLeadPitch(row, bar, 125, 130, 150));
        assertNull(RegionalPitchFrames.projectedLeadPitch(row, bar, 125, 105, 120));
    }
}
