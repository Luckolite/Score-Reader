// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import static org.junit.Assert.assertEquals;

import java.util.ArrayList;
import java.util.List;
import org.junit.Test;

public class CoincidentStaffTest {
    private static OmrScoreInterpreter.Staff staff(float y, float slope) {
        var staff = new OmrScoreInterpreter.Staff(y, y + 48, 12);
        staff.pitchSlope = slope;
        return staff;
    }

    @Test public void mergesRecoveredRulesAndKeepsThePrintedPair() {
        var upper = staff(60, .01f);
        var printed = staff(61, .01f);
        printed.printedPhase = true;
        var lower = staff(190, .01f);
        var rows = new ArrayList<>(List.of(upper, printed, staff(62, .01f), lower));
        PrintedStaffDiscovery.mergeCoincidentStaffs(rows, 1000);
        assertEquals(List.of(printed, lower), rows);
    }

    @Test public void isolatedHeaderLabelRequiresEveryMeterDigitAndNoShaft() {
        var upper = staff(24, 0);
        var lower = staff(108, 0);
        upper.count = lower.count = 2;
        lower.index = 1;
        var pair = List.of(upper, lower);
        var bar = new MeasureRegion(.1f, .9f, .1f, .9f);
        var labels = new byte[200 * 180];
        for (int top : new int[] {24, 48, 108, 132})
            for (int y = top; y < top + 24; y++)
                java.util.Arrays.fill(labels, y * 200 + 30, y * 200 + 46, OmrMeasurePostProcessor.SYMBOL);
        for (int y = 119; y < 125; y++)
            java.util.Arrays.fill(labels, y * 200 + 34, y * 200 + 42, OmrMeasurePostProcessor.NOTEHEAD);
        assertEquals(true, HeaderSymbolCleanup.pairedMeterIsland(labels, 200, 180, bar, pair, 38, 122, 34, 41));
        for (int y = 108; y < 132; y++)
            java.util.Arrays.fill(labels, y * 200 + 42, y * 200 + 44, OmrMeasurePostProcessor.STEM_OR_REST);
        assertEquals(false, HeaderSymbolCleanup.pairedMeterIsland(labels, 200, 180, bar, pair, 38, 122, 34, 41));
        java.util.Arrays.fill(labels, 24 * 200, 48 * 200, (byte) 0);
        java.util.Arrays.fill(labels, 108 * 200, 132 * 200, OmrMeasurePostProcessor.SYMBOL);
        assertEquals(false, HeaderSymbolCleanup.pairedMeterIsland(labels, 200, 180, bar, pair, 38, 122, 34, 41));
    }

    @Test public void requireBlankMarginsInBothViews() {
        var gray = new byte[200 * 80];
        java.util.Arrays.fill(gray, (byte) 228);
        var raw = gray.clone();
        assertEquals(true, OmrMeasurePostProcessor.blankStaffFragment(gray, raw, 200, 80, 5, 52, 12, 68));
        java.util.Arrays.fill(raw, 36 * 200 + 5, 36 * 200 + 53, (byte) 169);
        assertEquals(false, OmrMeasurePostProcessor.blankStaffFragment(gray, raw, 200, 80, 5, 52, 12, 68));
        assertEquals(false, OmrMeasurePostProcessor.blankStaffFragment(raw, gray, 200, 80, 5, 52, 12, 68));
    }

    @Test public void distinctRulesCanCrossOrShareLedgerLines() {
        var original = List.of(staff(60, -.01f), staff(61, .01f), staff(73, .01f));
        var rows = new ArrayList<>(original);
        PrintedStaffDiscovery.mergeCoincidentStaffs(rows, 1000);
        assertEquals(original, rows);
    }

    @Test public void coincidentSeedsWithDistinctPitchCalibrationStaySeparate() {
        var first = staff(60, 0);
        var second = staff(60, 0);
        second.pitchGap = 13;
        var rows = new ArrayList<>(List.of(first, second));
        PrintedStaffDiscovery.mergeCoincidentStaffs(rows, 1000);
        assertEquals(2, rows.size());
    }

    @Test public void separatedProjectionPeaksConvergeAfterPitchCalibration() {
        var first = staff(60, -.005f);
        var second = staff(65, -.006f);
        second.pitchBottom = first.pitchBottom + .5f;
        second.printedPhase = true;
        var other = staff(177, 0);
        var rows = new ArrayList<>(List.of(first, second, other));
        PrintedStaffDiscovery.mergeCoincidentStaffs(rows, 1000);
        assertEquals(List.of(second, other), rows);
    }

    @Test public void separatedPeaksMustAgreeAtBothPageEdges() {
        var first = staff(60, -.005f);
        var second = staff(65, 0);
        second.pitchBottom = first.pitchBottom;
        var rows = new ArrayList<>(List.of(first, second));
        PrintedStaffDiscovery.mergeCoincidentStaffs(rows, 1000);
        assertEquals(2, rows.size());
    }
}
