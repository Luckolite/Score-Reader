// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.Arrays;
import java.util.List;
import org.junit.Test;
import static org.junit.Assert.*;

public class RuledStripDividersTest {
    private static final int W = 1500, H = 220;
    private static final List<Integer> BARS = List.of(85, 370, 651, 904, 1170, 1420);
    private final byte[] labels = new byte[W * H], ink = new byte[W * H];

    public RuledStripDividersTest() {
        Arrays.fill(ink, (byte)248);
        for (int j = 0; j <= 4; j++)
            Arrays.fill(ink, (65 + j * 20) * W + 65, (65 + j * 20) * W + 1430, (byte)93);
    }

    private void rule(int x, float tilt, boolean extended) {
        for (int y = 65; y < (extended ? 171 : 146); y++) {
            int p = y * W + x + Math.round((y - 105) * tilt);
            Arrays.fill(ink, p - 1, p + 2, (byte)58);
        }
    }

    private List<Integer> repair(List<Integer> before) {
        return RuledStripDividers.repair(labels, ink, W, H, 65, 20, 0, before);
    }

    @Test public void similarlyRakedDividersAreDistinctFromAttachedStems() {
        for (int x : BARS) rule(x, -.21f, false);
        rule(500, -.21f, false);
        for (int y = 108; y < 137; y++)
            Arrays.fill(labels, y * W + 489, y * W + 506, (byte)2);
        assertEquals(BARS, repair(List.of(85, 370, 1420)));
    }

    @Test public void sharedDividersProveAThroughRuleAndDoubleBar() {
        for (int x : BARS) rule(x, 0, true);
        rule(895, 0, true);
        var restored = repair(List.of(85, 370, 651, 1420));
        assertEquals(BARS.size(), restored.size());
        assertTrue(restored.get(3) >= 895 && restored.get(3) <= 904);
        assertEquals(BARS.subList(4, 6), restored.subList(4, 6));
    }

    @Test public void isolatedStrokesAndNonMusicalExtensionsCannotVote() {
        var before = List.of(85, 370, 1420);
        rule(501, -.15f, false);
        rule(780, .15f, false);
        rule(1100, 0, false);
        assertSame(before, repair(before));
        assertTrue(RuledStripDividers.scan(labels, ink, W, H, 160, 20, 0).isEmpty());
        assertTrue(RuledStripDividers.scan(labels, new byte[0], W, H, 65, 20, 0).isEmpty());
    }

    @Test public void headMaterialBeforeALateClefPreservesAnActualPickup() {
        for (int x : BARS) rule(x, -.18f, false);
        Arrays.fill(labels, 75 * W + 340, 75 * W + 391, (byte)3);
        for (int y = 76; y < 100; y++)
            Arrays.fill(labels, y * W + 340, y * W + 391, (byte)3);
        assertEquals(BARS.subList(1, BARS.size()), repair(BARS));
        for (int y = 75; y < 109; y++)
            Arrays.fill(labels, y * W + 150, y * W + 185, (byte)2);
        assertSame(BARS, repair(BARS));
    }
}
