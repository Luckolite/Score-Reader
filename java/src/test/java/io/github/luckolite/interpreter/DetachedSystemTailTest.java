// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.Arrays;
import java.util.List;
import org.junit.Test;
import static org.junit.Assert.assertEquals;

public final class DetachedSystemTailTest {
    private static final int WIDTH = 480, HEIGHT = 235, GAP = 10, CLOSING = 260;
    private static final List<Integer> OVERLONG = List.of(30, 120, CLOSING, 350, 440);

    @Test
    public void pairedStaffsEndTogetherBeforeTwoRailLessSpans() {
        var rows = new int[] {65, 151};
        byte[] original = paper();
        for (int top : rows) staff(original, top, CLOSING);
        var system = system(rows);
        verify(system, original.clone(), original);
        assertEquals(List.of(30, 120, CLOSING), system.boundaries);
    }

    @Test
    public void aContinuingStaffInEitherRasterPreservesTheTail() {
        var rows = new int[] {65, 151};
        byte[] original = paper(), prepared = paper();
        for (int top : rows) {
            staff(original, top, CLOSING);
            staff(prepared, top, CLOSING);
        }
        staff(original, rows[1], 440);
        var system = system(rows);
        verify(system, prepared, original);
        assertEquals(OVERLONG, system.boundaries);
    }

    @Test
    public void oneStaffNeedsItsOwnFiniteClosingRule() {
        var rows = new int[] {65};
        byte[] original = paper();
        staff(original, rows[0], CLOSING);
        var system = system(rows);
        verify(system, original.clone(), original);
        assertEquals(OVERLONG, system.boundaries);
        for (int row = rows[0]; row <= rows[0] + 4 * GAP; row++) original[row * WIDTH + CLOSING] = 20;
        verify(system, original.clone(), original);
        assertEquals(List.of(30, 120, CLOSING), system.boundaries);
    }

    private static void verify(OmrMeasurePostProcessor.SystemRun system, byte[] prepared, byte[] original) {
        OmrMeasurePostProcessor.trimDetachedSystemTails(List.of(system), prepared, original, WIDTH, HEIGHT);
    }

    private static OmrMeasurePostProcessor.SystemRun system(int[] tops) {
        var system = new OmrMeasurePostProcessor.SystemRun(row(tops[0]));
        for (int i = 1; i < tops.length; i++) system.members.add(row(tops[i]));
        system.lastStaff = system.members.get(system.members.size() - 1);
        system.bottom = system.lastStaff.bottom();
        return system;
    }

    private static OmrMeasurePostProcessor.StaffRun row(int top) {
        return new OmrMeasurePostProcessor.StaffRun(top, top + 4 * GAP, GAP, 30, 440, OVERLONG, 0);
    }

    private static byte[] paper() {
        byte[] raster = new byte[WIDTH * HEIGHT];
        Arrays.fill(raster, (byte) 240);
        return raster;
    }

    private static void staff(byte[] raster, int top, int end) {
        for (int row = top; row <= top + 4 * GAP; row += GAP)
            Arrays.fill(raster, row * WIDTH + 30, row * WIDTH + end + 1, (byte) 20);
    }
}
