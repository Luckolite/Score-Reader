// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.Arrays;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import org.junit.Test;
import static org.junit.Assert.*;

public class StackedChordSignsTest {
    private static final int W = 120;
    private static void rect(byte[] labels, int left, int right, int top, int bottom) {
        for (int y = top; y <= bottom; y++)
            Arrays.fill(labels, y * W + left, y * W + right + 1, (byte) 3);
    }

    private static int[] read(boolean bowl, int offset, boolean extraHead, int bridge) throws Exception {
        var ink = new byte[W * 145];
        rect(ink, 41, 43, 21, 78);
        rect(ink, 49, 51, 18, 75);
        for (int x = 38; x <= 54; x++) {
            int y = 39 - (x - 38) / 4;
            rect(ink, x, x, y, y + 7);
            rect(ink, x, x, y + 21, y + 28);
        }
        rect(ink, 33, 35, 64, 112);
        if (bowl) {
            rect(ink, 42, 48, 88, 103);
            for (int x = 35; x <= 46; x++) {
                int y = 110 - (x - 35);
                rect(ink, x, x, y, y + 2);
            }
            rect(ink, 35, 45, 88, 90);
        }
        rect(ink, 33, 51, 71, 70 + bridge);
        int area = 0;
        for (byte b : ink) if (b != 0) area++;
        var omr = OmrScoreInterpreter.class;
        var component = Class.forName(omr.getName() + "$Component");
        var candidate = Class.forName(omr.getName() + "$AccidentalCandidate");
        var box = component.getDeclaredConstructor(int.class, int.class, int.class, int.class,
                int.class, float.class, float.class);
        box.setAccessible(true);
        var glyph = candidate.getDeclaredConstructor(component, byte.class);
        glyph.setAccessible(true);
        Object parent = glyph.newInstance(box.newInstance(area, 33, 54, 18, 112, 44f, 65f), (byte) 3);
        Object high = box.newInstance(350, 62, 85, 40, 59, 74f, 50f);
        Object low = box.newInstance(350, 62 + offset, 85 + offset, 89, 108, 74f + offset, 99f);
        Object other = box.newInstance(300, 84, 105, 41, 61, 94f, 51f);
        var staff = new OmrScoreInterpreter.Staff(30, 110, 20);
        var result = new IdentityHashMap<Object, Object>();
        var split = ChordAccidentalEvidence.class.getDeclaredMethod("separateStackedChordSigns", byte[].class, int.class, int.class,
                candidate, List.class, List.class, OmrScoreInterpreter.Staff.class, Map.class,
                byte[].class, byte[].class, ExactComponentMembers.Collector.class);
        split.setAccessible(true);
        var before = ink.clone();
        split.invoke(null, ink, W, 145, parent, extraHead ? List.of(high, other, low) : List.of(high, low),
                List.of(staff), staff, result, null, null, null);
        assertArrayEquals(before, ink);
        if (result.isEmpty()) return new int[0];
        assertEquals(2, result.size());
        var value = result.get(high).getClass().getDeclaredMethod("accidental");
        value.setAccessible(true);
        return new int[] {(int) value.invoke(result.get(high)), (int) value.invoke(result.get(low))};
    }

    @Test public void thinStaffBridgesLeaveSeparateSharpAndFlat() throws Exception {
        for (int width : new int[] {1, 2, 3})
            assertArrayEquals(new int[] {1, -1}, read(true, 0, false, width));
    }

    @Test public void aStemWithoutABowlCannotClaimAFlat() throws Exception {
        assertEquals(0, read(false, 0, false, 2).length);
    }

    @Test public void requireUniqueOwnersInOneChord() throws Exception {
        assertEquals(0, read(true, 0, true, 2).length);
        assertEquals(0, read(true, 16, false, 2).length);
    }
}
