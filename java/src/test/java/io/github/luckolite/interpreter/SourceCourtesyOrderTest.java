// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.IdentityHashMap;
import java.util.List;
import org.junit.Test;
import static org.junit.Assert.assertEquals;

public final class SourceCourtesyOrderTest {
    private static final int HEIGHT = 500;
    private final MeasureRegion closing = new MeasureRegion(.58f,.86f,.24f,.53f);
    private final MeasureRegion opening = new MeasureRegion(.14f,.37f,.26f,.50f);

    @Test public void keepsPrintedCourtesyWhenDifferentStaffOwnersHaveOverlappingBoxes() throws Exception {
        assertEquals(1, endings(endingStaff(), nextStaff(), true));
    }

    @Test public void abstainsWithoutUniqueIndependentOwnershipOfTheNextMeasure() throws Exception {
        assertEquals(0, endings(endingStaff(), nextStaff(), false));
    }

    @Test public void doesNotPromoteOrdinaryOverlapToASeparateCourtesyBoundary() throws Exception {
        var ending = endingStaff();
        ending.provedContinuation.courtesyCancellation = null;
        assertEquals(0, endings(ending, nextStaff(), true));
    }

    private OmrScoreInterpreter.Staff endingStaff() {
        var staff = new OmrScoreInterpreter.Staff(130,170,10);
        staff.producedRegions = new IdentityHashMap<>();
        staff.producedRegions.put(closing,true);
        var member = new SelectedMeasureOrigins.PhysicalMember(
                staff, new int[]{130,140,150,160,170},10,90,430,0,null);
        member.courtesyCancellation = new CourtesyCancellationClosing.Witness(430,446,150,170,10);
        staff.provedContinuation = member;
        return staff;
    }

    private OmrScoreInterpreter.Staff nextStaff() {
        return new OmrScoreInterpreter.Staff(218,258,10);
    }

    private int endings(OmrScoreInterpreter.Staff ending, OmrScoreInterpreter.Staff next, boolean nextOwns)
            throws Exception {
        if (nextOwns) {
            next.producedRegions = new IdentityHashMap<>();
            next.producedRegions.put(opening,true);
        }
        var method = KeySignatureChanges.class.getDeclaredMethod("courtesyEndings",List.class,List.class,int.class);
        method.setAccessible(true);
        return ((List<?>)method.invoke(null,List.of(closing,opening),List.of(ending,next),HEIGHT)).size();
    }
}
