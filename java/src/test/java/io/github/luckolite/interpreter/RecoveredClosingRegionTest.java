// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import org.junit.Test;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public final class RecoveredClosingRegionTest {
    @Test public void usesTheOwningInsetBoxRatherThanThePhysicalCapColumn() throws Exception {
        var member = new SelectedMeasureOrigins.PhysicalMember(
                new Object(), new int[]{30,41,52,63,74}, 11, 20, 180, 0, null);
        member.recoveredClosing = new SelectedMeasureOrigins.RecoveredClosing(154, null);
        var earlier = new MeasureRegion(.20f, .65f, .20f, .50f, 0);
        var inset = new MeasureRegion(.66f, .87f, .22f, .53f, 0);
        var foreign = new MeasureRegion(.66f, .87f, .54f, .76f, 0);
        member.resolvedRegions.put(earlier, true);
        member.resolvedRegions.put(inset, true);
        var matches = OmrScoreInterpreter.class.getDeclaredMethod("recoveredTerminalMeasure",
                SelectedMeasureOrigins.PhysicalMember.class, MeasureRegion.class, int.class);
        matches.setAccessible(true);
        assertTrue((Boolean) matches.invoke(null, member, inset, 200));
        assertFalse((Boolean) matches.invoke(null, member, earlier, 200));
        assertFalse((Boolean) matches.invoke(null, member, foreign, 200));
        member.resolvedRegions.put(foreign, true);
        assertFalse((Boolean) matches.invoke(null, member, inset, 200));
    }
}
