// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import org.junit.Test;
import static org.junit.Assert.*;

public class LedgerTransferTest {
    private static final int W = 220, H = 220;

    private static void fill(byte[] ink, int x, int y, int w, int h, byte label) {
        for (int row = y; row < y+h; row++) Arrays.fill(ink, row*W+x, row*W+x+w, label);
    }

    private static byte[] staff() {
        var ink = new byte[W * H];
        Arrays.fill(ink, (byte) 255);
        for (int y = 30; y <= 110; y += 20) fill(ink, 0, y, W, 2, (byte) 0);
        return ink;
    }

    @Test public void brokenCueNeedsLabelledCrownBowlTailAndBassReturn() {
        var ink = staff();
        var mask = new byte[W*H];
        var frame = new OmrScoreInterpreter.Staff(30, 110, 20);
        for (int[] box : new int[][]{{63, 55, 8, 12}, {45, 93, 15, 10}, {42, 120, 14, 11}}) {
            fill(ink, box[0], box[1], box[2], box[3], (byte) 0);
            fill(mask, box[0], box[1], box[2], box[3], OmrMeasurePostProcessor.CLEF_OR_KEY);
        }
        fill(ink, 50, 72, 10, 14, (byte) 0);
        fill(ink, 130, 39, 9, 10, (byte) 0);
        fill(ink, 148, 34, 8, 30, (byte) 0);
        fill(ink, 138, 65, 9, 8, (byte) 0);
        fill(ink, 129, 73, 11, 5, (byte) 0);
        fill(ink, 162, 40, 6, 6, (byte) 0);
        var partial = ink.clone();
        fill(ink, 162, 55, 6, 6, (byte) 0);
        assertTrue(OmrScoreInterpreter.brokenTrebleReturn(mask, ink, ink, W, H, 90, frame));
        assertFalse(OmrScoreInterpreter.brokenTrebleReturn(mask, ink, partial, W, H, 90, frame));
        fill(mask, 42, 120, 14, 11, (byte) 0);
        assertFalse(OmrScoreInterpreter.brokenTrebleReturn(mask, ink, ink, W, H, 90, frame));
    }

    @Test public void wideFirstGapDoesNotAddASpaceToTheLowerRules() throws Exception {
        var ink = staff();
        var mask = new byte[W*H];
        var staff = new OmrScoreInterpreter.Staff(30, 110, 20);
        staff.count = 2;
        staff.index = 1;
        var c = Class.forName(OmrScoreInterpreter.class.getName()+"$Component");
        var ctor = c.getDeclaredConstructors()[0];
        ctor.setAccessible(true);
        var head = ctor.newInstance(380, 79, 101, 145, 165, 90f, 156f);
        var method = OmrScoreInterpreter.class.getDeclaredMethod("expandedBassStep", byte[].class,
                byte[].class, byte[].class, int.class, int.class, c, OmrScoreInterpreter.Staff.class, int.class);
        method.setAccessible(true);
        for (int y : new int[]{135, 155}) {
            fill(mask, 72, y, 37, 3, OmrMeasurePostProcessor.SYMBOL);
            fill(ink, 72, y, 37, 3, (byte) 0);
        }
        assertEquals(-4, method.invoke(null, mask, ink, ink, W, H, head, staff, -5));
        assertEquals(-5, method.invoke(null, mask, ink, staff(), W, H, head, staff, -5));
        fill(mask, 72, 135, 37, 3, (byte) 0);
        assertEquals(-5, method.invoke(null, mask, ink, ink, W, H, head, staff, -5));
    }

    private static ScoreNoteEvent note(float beat, int staff, int step, int beams, int value) {
        return new ScoreNoteEvent(0, beat / 4, step, staff, 2, staff == 0 ? .2f : .6f, false,
                0, beams, ScoreNoteEvent.ACCIDENTAL_FROM_KEY, value, 1, 0, 0, staff == 0 ? 30 : 18);
    }

    @Test public void independentQuarterChordsBoundTheChangeOfSubdivision() throws Exception {
        var row = new ArrayList<ScoreNoteEvent>();
        var hold = note(.18f, 0, 4, 0, 2);
        row.add(hold);
        for (int i = 0; i < 8; i++) {
            row.add(note(i*.25f, 1, i, 2, 0));
            if (i % 2 == 0) {
                row.add(note(i*.25f, 0, 2, 1, 0));
                row.add(note(i*.25f, 0, 9, 1, 0));
            }
        }
        for (int beat = 2; beat < 4; beat++) {
            row.add(note(beat, 0, 3, 0, 1));
            row.add(note(beat, 0, 6, 0, 1));
            for (int slot = 0; slot < 3; slot++) {
                row.add(note(beat + slot / 3f, 1, 4, 1, 0));
                row.add(note(beat + slot / 3f, 1, -3, 1, 0));
            }
        }
        var plan = new IdentityHashMap<ScoreNoteEvent, GrandStaffPulseClock.Placement>();
        var method = GrandStaffPulseClock.class.getDeclaredMethod("dividedOctaveBass", List.class, Map.class);
        method.setAccessible(true);
        method.invoke(null, row, plan);
        assertEquals(row.size(), plan.size());
        assertEquals(0, plan.get(hold).onset(), 0);
        assertEquals(2, plan.get(hold).duration(), 0);
        assertEquals(1/3.0, plan.get(row.get(row.size()-1)).duration(), 0);
        row.remove(hold);
        plan.clear();
        method.invoke(null, row, plan);
        assertTrue(plan.isEmpty());
    }
}
