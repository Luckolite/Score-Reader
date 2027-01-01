// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.Arrays;
import java.util.List;
import org.junit.Test;
import static org.junit.Assert.*;
import static io.github.luckolite.interpreter.OmrMeasurePostProcessor.*;

public class MarginStaffEvidenceTest {
    private static final int W = 820, H = 260;
    private static final List<Integer> CUTS = List.of(10, 120, 320, 520, 700, 810);
    private final byte[] labels = new byte[W * H], ink = new byte[W * H];

    public MarginStaffEvidenceTest() {
        Arrays.fill(ink, (byte) 255);
        for (int top : new int[]{52, 162}) lines(ink, top, 120, 700, 0, true);
    }

    private void lines(byte[] raster, int top, int first, int last, int tone, boolean marked) {
        for (int row = top; row <= top + 48; row += 12)
            for (int x = first; x <= last; x++) {
                raster[row * W + x] = (byte) tone;
                if (marked) labels[row * W + x] = STAFF;
            }
    }

    private List<Integer> trimmed(byte[] prepared, boolean paired, List<Integer> cuts) {
        var system = new SystemRun(new StaffRun(52, 100, 12, 10, 810, cuts, 0));
        if (paired) {
            system.lastStaff = new StaffRun(162, 210, 12, 10, 810, cuts, 0);
            system.members.add(system.lastStaff);
            system.bottom = 210;
        }
        MarginStaffEvidence.trim(List.of(system), labels, prepared, ink, W, H);
        if (system.untimedHeaderCut >= 0) {
            assertEquals(cuts.get(0), system.boundaries.get(0));
            assertEquals(system.untimedHeaderCut, system.boundaries.get(1).intValue());
            return system.boundaries.subList(1, system.boundaries.size());
        }
        return system.boundaries;
    }

    @Test
    public void bothMarginsStopBeforeIsolatedBackgroundMarks() {
        for (int x : new int[]{42, 763, 786})
            for (int y = 48; y < 57; y++) {
                Arrays.fill(ink, y * W + x, y * W + x + 9, (byte) 0);
                Arrays.fill(labels, y * W + x, y * W + x + 9, NOTEHEAD);
            }
        assertEquals(List.of(120, 320, 520, 700), trimmed(ink.clone(), true, CUTS));
        assertEquals(List.of(120, 320, 520, 700),
                trimmed(ink.clone(), true, List.of(120, 320, 520, 700, 760, 810)));
    }

    @Test
    public void skippingTheMarginDoesNotTrimAnOpeningTwice() {
        var row = new SystemRun(new StaffRun(52, 100, 12, 10, 810, CUTS, 0));
        row.lastStaff = new StaffRun(162, 210, 12, 10, 810, CUTS, 0);
        row.members.add(row.lastStaff);
        row.bottom = 210;
        for (int y = 54; y < 87; y++)
            Arrays.fill(labels, y * W + 185, y * W + 202, CLEF_OR_KEY);
        var systems = new StaffSystems(List.of(row), ink, W, H);
        var before = systems.measures(labels, null);
        MarginStaffEvidence.trim(List.of(row), labels, ink.clone(), ink, W, H);
        var after = systems.measures(labels, null);
        assertEquals(3, after.size());
        assertEquals(before.subList(1, 4), after);
    }

    @Test
    public void oneContinuingStaffOrFaintUnlabelledResumptionVetoesTrim() {
        lines(ink, 162, 10, 120, 0, true);
        var prepared = ink.clone();
        lines(prepared, 52, 754, 810, 232, false);
        assertEquals(CUTS, trimmed(prepared, true, CUTS));
        prepared = ink.clone();
        lines(ink, 162, 754, 810, 232, false);
        assertEquals(CUTS, trimmed(prepared, true, CUTS));
    }

    @Test
    public void ambiguousGeometryIsUntouched() {
        assertEquals(CUTS, trimmed(ink.clone(), false, CUTS));
        assertEquals(CUTS, trimmed(ink, true, CUTS));
        Arrays.fill(labels, (byte) 0);
        assertEquals(CUTS, trimmed(ink.clone(), true, CUTS));
    }
}
