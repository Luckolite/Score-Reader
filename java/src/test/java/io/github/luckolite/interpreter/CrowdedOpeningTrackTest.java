// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.ArrayList;
import java.util.List;
import org.junit.Test;
import static org.junit.Assert.*;

public final class CrowdedOpeningTrackTest {
    private final SelectedMeasureOrigins origins = new SelectedMeasureOrigins();
    private final StaffPitchTrack fallback = StaffPitchTrack.linear(900, 190, 12, .04f);
    private final OmrMeasurePostProcessor.StaffRun staff = new OmrMeasurePostProcessor.StaffRun(
            142, 190, 12, 70, 810, List.of(70, 420, 500, 615, 720, 810), .04f, fallback);
    private final SelectedMeasureOrigins.PhysicalMember owner;
    private final List<float[]> samples = new ArrayList<>();

    public CrowdedOpeningTrackTest() {
        origins.born(staff, null, 12, 70, 810, .04f, fallback);
        owner = origins.member(staff, 12, 70, 810, .04f, fallback);
        for (int x = 84; x <= 420; x += 24)
            samples.add(new float[]{x, 190 + .14f * (420 - x), 12});
    }

    @Test public void onlyMeasuredOpeningMoves() {
        origins.markVerifiedSuffix(staff, 550, 795);
        var suffix = owner.verifiedSuffix;
        OmrMeasurePostProcessor.retainCrowdedOpening(staff, origins, samples, 420);
        assertSame(suffix, owner.verifiedSuffix);
        assertSame(fallback, owner.track);
        assertNotNull(owner.recoveredOpening);
        assertEquals(225f, owner.recoveredOpening.pitch().at(170)[0], .01);
        assertNull(owner.recoveredOpening.pitch().at(80));
        assertNull(owner.recoveredOpening.pitch().at(430));
    }

    @Test public void overlappingMeasuredSuffixBlocksReassignment() {
        origins.markVerifiedSuffix(staff, 400, 790);
        OmrMeasurePostProcessor.retainCrowdedOpening(staff, origins, samples, 420);
        assertNull(owner.recoveredOpening);
    }

    @Test public void brokenOrAlreadyAlignedTraceDoesNotTakeOwnership() {
        samples.get(3)[1] += 70;
        OmrMeasurePostProcessor.retainCrowdedOpening(staff, origins, samples, 420);
        assertNull(owner.recoveredOpening);
        for (var p : samples) p[1] = fallback.at(p[0])[0];
        OmrMeasurePostProcessor.retainCrowdedOpening(staff, origins, samples, 420);
        assertNull(owner.recoveredOpening);
    }
}
