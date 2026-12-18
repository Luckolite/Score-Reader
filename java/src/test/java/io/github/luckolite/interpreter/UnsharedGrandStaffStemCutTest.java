// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import static org.junit.Assert.*;

import java.util.List;
import org.junit.Test;

public final class UnsharedGrandStaffStemCutTest {
    @Test
    public void OffsetUpperStemCannotPromoteAnUnpairedBassCut() throws Exception {
        assertEquals(List.of(20, 160, 310, 400), measures(true, true, false, false));
    }

    @Test
    public void independentPrintedBridgeKeepsTheCut() throws Exception {
        assertEquals(List.of(20, 160, 241, 310, 400), measures(true, true, true, false));
    }

    @Test
    public void weakPairEvidenceAndUnownedLowerCutRemain() throws Exception {
        assertEquals(List.of(20, 160, 241, 310, 400), measures(false, true, false, false));
        assertEquals(List.of(20, 160, 241, 310, 400), measures(true, false, false, false));
    }

    @Test
    public void cutOwnedByBothStavesRemains() throws Exception {
        assertEquals(List.of(20, 160, 241, 310, 400), measures(true, true, false, true));
    }

    private static List<?> measures(boolean paired, boolean nearbyHead, boolean bridge, boolean shared)
            throws Exception {
        var page = new IndependentGrandStaffBarOriginalTest.Page("noNeighbor");
        // Reuse the two-staff paper and retain its central original rule outside both tested cuts.
        page.rect(160, 79, 1, 181, 1);
        if (paired) page.rect(310, 79, 1, 181, 1);
        if (nearbyHead) {
            page.oval(247, 86, true);
            page.rect(244, 86, 1, 40, 1);
        }
        if (bridge) page.rect(241, 79, 1, 181, 1);
        var cls = OmrMeasurePostProcessor.class;
        var staff = Class.forName(cls.getName() + "$StaffRun");
        var ctor = staff.getDeclaredConstructor(int.class, int.class, float.class, int.class,
                int.class, List.class, float.class);
        ctor.setAccessible(true);
        var upper = ctor.newInstance(80, 128, 12f, 20, 400,
                shared ? List.of(20, 160, 241, 310, 400) : List.of(20, 160, 310, 400), 0f);
        var lower = ctor.newInstance(210, 258, 12f, 20, 400, List.of(20, 160, 241, 310, 400), 0f);
        var merge = cls.getDeclaredMethod("mergeAlignedStaffs", List.class, byte[].class,
                byte[].class,int.class, int.class);
        merge.setAccessible(true);
        var systems = (List<?>) merge.invoke(null, List.of(upper, lower), page.l, page.g,
                IndependentGrandStaffBarOriginalTest.W, IndependentGrandStaffBarOriginalTest.H);
        assertEquals(1, systems.size());
        var boundaries = systems.get(0).getClass().getDeclaredField("boundaries");
        boundaries.setAccessible(true);
        return (List<?>) boundaries.get(systems.get(0));
    }
}
