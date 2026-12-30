// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.Arrays;
import java.util.List;
import org.junit.Test;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertSame;

public final class JoinedDividerOwnershipTest {
    private static final int WIDTH = 900, HEIGHT = 420, UPPER = 130, LOWER = 266, GAP = 12;
    private static final List<Integer> SHARED = List.of(82, 220, 420, 686, 810);
    private static final List<Integer> EXTRA = List.of(82, 220, 420, 459, 686, 810);

    @Test public void rejectsAOneLaneStrokeInAProvedConnectedFrame() {
        assertEquals(SHARED, reconcile(row(false, false), image(true, false), image(true, false)));
    }

    @Test public void retainsGenuineShortMeasuresAndFullyPrintedOneLaneRules() {
        assertEquals(EXTRA, reconcile(row(true, false), image(true, true), image(true, true)));
        assertEquals(EXTRA, reconcile(row(false, false), image(true, true), image(true, true)));
    }

    @Test public void leavesDisconnectedAndMixedRostersAlone() {
        var disconnected = row(false, false);
        assertSame(disconnected.boundaries, reconcile(disconnected, image(false, false), image(false, false)));
        var mixed = row(false, true);
        assertSame(mixed.boundaries, reconcile(mixed, image(true, false), image(true, false)));
    }

    @Test public void requiresBothPlanesToEstablishTheConvention() {
        var pair = row(false, false);
        assertSame(pair.boundaries, reconcile(pair, image(true, false), image(false, false)));
    }

    private static OmrMeasurePostProcessor.SystemRun row(boolean upperAlso, boolean mixed) {
        var upper = new OmrMeasurePostProcessor.StaffRun(
                UPPER, UPPER + GAP * 4, GAP, 82, 810, upperAlso ? EXTRA : SHARED, 0);
        var lower = new OmrMeasurePostProcessor.StaffRun(LOWER, LOWER + GAP * 4, GAP, 82, 810, EXTRA, 0);
        var row = new OmrMeasurePostProcessor.SystemRun(upper);
        row.members.add(lower);
        row.lastStaff = lower;
        row.bottom = lower.bottom();
        row.boundaries = EXTRA;
        if (mixed) row.members.add(new OmrMeasurePostProcessor.StaffRun(345, 393, GAP, 82, 810, EXTRA, 0));
        return row;
    }

    private static List<Integer> reconcile(OmrMeasurePostProcessor.SystemRun row, byte[] raw, byte[] prepared) {
        return OmrMeasurePostProcessor.reconcileJoinedDividers(row, prepared, raw, WIDTH, HEIGHT);
    }

    private static byte[] image(boolean connected, boolean fullOwner) {
        var ink = new byte[WIDTH * HEIGHT];
        Arrays.fill(ink, (byte) 205);
        for (int staff : new int[] {UPPER, LOWER})
            for (int line = 0; line < 5; line++)
                Arrays.fill(ink, (staff + line * GAP) * WIDTH + 82, (staff + line * GAP) * WIDTH + 811, (byte) 65);
        for (int x : SHARED) {
            if (connected) stroke(ink, x, UPPER, LOWER + 4 * GAP, LOWER, .06f);
            else {
                stroke(ink, x, UPPER, UPPER + 4 * GAP, UPPER + 4 * GAP, 0);
                stroke(ink, x, LOWER, LOWER + 4 * GAP, LOWER, 0);
            }
        }
        stroke(ink, 459, fullOwner ? LOWER : LOWER + 12, fullOwner ? LOWER + 4 * GAP : LOWER + 35, LOWER, 0);
        return ink;
    }

    private static void stroke(byte[] ink, int x, int first, int last, int anchor, float lean) {
        for (int y = first; y <= last; y++)
            ink[y * WIDTH + Math.round(x + (y - anchor) * lean)] = 42;
    }

    @Test public void oneClippedMemberCannotSplitAConcertedAttack() {
        var common = List.of(70, 360, 820);
        var cuts = List.of(70, 360, 600, 820);
        var upper = new OmrMeasurePostProcessor.StaffRun(50, 98, GAP, 70, 820, common, 0);
        var middle = new OmrMeasurePostProcessor.StaffRun(170, 218, GAP, 70, 600, List.of(70, 360, 600), 0);
        var lower = new OmrMeasurePostProcessor.StaffRun(290, 338, GAP, 70, 820, common, 0);
        var row = new OmrMeasurePostProcessor.SystemRun(upper);
        row.members.add(middle);
        row.members.add(lower);
        row.boundaries = cuts;
        var labels = new byte[WIDTH * HEIGHT];
        var ink = new byte[WIDTH * HEIGHT];
        Arrays.fill(ink, (byte) 255);
        for (int y : new int[]{70, 190, 310})
            for (int dy = -5; dy <= 5; dy++) {
                int offset = (y + dy) * WIDTH + 590;
                Arrays.fill(labels, offset, offset + 14, OmrMeasurePostProcessor.NOTEHEAD);
                Arrays.fill(ink, offset, offset + 14, (byte) 10);
            }
        assertEquals(common, OmrMeasurePostProcessor.clippedMemberCuts(row, labels, ink, ink.clone(), WIDTH, HEIGHT));
        byte[] missing = ink.clone();
        Arrays.fill(missing, WIDTH * 140, WIDTH * 240, (byte) 255);
        assertSame(cuts, OmrMeasurePostProcessor.clippedMemberCuts(row, labels, ink, missing, WIDTH, HEIGHT));
        row.members.set(2, new OmrMeasurePostProcessor.StaffRun(290, 338, GAP, 70, 820, cuts, 0));
        assertSame(cuts, OmrMeasurePostProcessor.clippedMemberCuts(row, labels, ink, ink.clone(), WIDTH, HEIGHT));
    }
}
