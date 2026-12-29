// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import java.util.List;
import org.junit.Test;

public final class BoundedTailPitchTest {
    private static final int[] ROWS = {100, 111, 120, 132, 140};

    @Test public void usesTheOriginalRailsBeforeTheMeasuredContinuation() {
        var member = frame(true, false);
        assertArrayEquals(new float[]{100, 111, 120, 132, 140}, member.physicalRows(250, 500), .001f);
        assertArrayEquals(new float[]{107, 118, 129, 140, 151}, member.physicalRows(380, 500), .001f);
    }

    @Test public void keepsTheBoundWhenGeometryAdoptsTheSameFrame() {
        var member = frame(true, true);
        assertEquals(140, member.physicalRows(250, 500)[4], .001f);
        assertEquals(151, member.physicalRows(380, 500)[4], .001f);
    }

    @Test public void existingFullyTrackedContinuationsRetainTheirPhase() {
        var member = frame(false, false);
        assertEquals(147, member.physicalRows(250, 500)[4], .001f);
    }

    private static SelectedMeasureOrigins.PhysicalMember frame(boolean bounded, boolean replace) {
        var owner = new Object();
        var origins = new SelectedMeasureOrigins();
        var track = new StaffPitchTrack(List.of(new float[]{100,143,10},new float[]{250,147,11},
                new float[]{380,151,11},new float[]{425,153,11}));
        origins.born(owner, ROWS, 10, 100, 425, 0, track);
        if (bounded) origins.markBoundedContinuation(owner, 350, 418);
        else origins.markCurvedOwnership(owner, 350, 418);
        if (!replace) return origins.member(owner,10,100,425,0,track);
        var replacement = new Object();
        origins.replaced(owner,replacement,10,110,420,0,track);
        return origins.member(replacement,10,110,420,0,track);
    }
}
