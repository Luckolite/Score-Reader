// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import static org.junit.Assert.*;
import java.util.Arrays;
import org.junit.Test;

public class ClosedHeadFragmentJoinerTest {
    private static final int W = 160, H = 100;

    private byte[] gray(int interior) {
        byte[] result = new byte[W * H];
        Arrays.fill(result, (byte) 240);
        for (int y = 35; y <= 65; y++)
            for (int x = 60; x <= 100; x++) {
                double e = (x - 80) * (x - 80) / 196.0 + (y - 50) * (y - 50) / 100.0;
                if (e <= 1) result[y * W + x] = 50;
                if ((x - 80) * (x - 80) / 121.0 + (y - 50) * (y - 50) / 49.0 <= 1)
                    result[y * W + x] = (byte) interior;
            }
        return result;
    }

    private ClosedHeadFragmentJoiner.Box a() {
        return new ClosedHeadFragmentJoiner.Box(67, 44, 79, 58, 73, 51);
    }

    private ClosedHeadFragmentJoiner.Box b() {
        return new ClosedHeadFragmentJoiner.Box(80, 42, 91, 56, 86, 49);
    }

    @Test
    public void paleFilledRingIsOneHead() {
        var joined = ClosedHeadFragmentJoiner.join(gray(178), W, H, 20, a(), b());
        assertNotNull(joined);
        assertEquals(80, joined.x(), .1);
        assertEquals(50, joined.y(), .1);
        assertTrue(joined.filled());
    }

    @Test
    public void hollowRingAlsoJoins() {
        var joined = ClosedHeadFragmentJoiner.join(gray(240), W, H, 20, a(), b());
        assertNotNull(joined);
        assertFalse(joined.filled());
    }

    @Test
    public void rawClosedBoundaryIsRequired() {
        byte[] g = gray(178);
        for (int x = 60; x <= 100; x++) g[50 * W + x] = (byte) 240;
        assertNull(ClosedHeadFragmentJoiner.join(g, W, H, 20, a(), b()));
    }

    @Test
    public void twoVerticalChordHeadsRemainDistinct() {
        var lower = new ClosedHeadFragmentJoiner.Box(80, 58, 91, 72, 86, 66);
        assertNull(ClosedHeadFragmentJoiner.join(gray(178), W, H, 20, a(), lower));
    }

    @Test
    public void ordinaryFullSizeHeadsAreNotFragments() {
        var whole = new ClosedHeadFragmentJoiner.Box(67, 40, 94, 60, 80, 50);
        assertNull(ClosedHeadFragmentJoiner.join(gray(178), W, H, 20, whole, b()));
    }

    @Test
    public void separateUnisonHeadsRemainDistinct() {
        var right = new ClosedHeadFragmentJoiner.Box(95, 42, 106, 56, 101, 49);
        assertNull(ClosedHeadFragmentJoiner.join(gray(178), W, H, 20, a(), right));
    }

    @Test
    public void blankPaperHasNoClosedPocket() {
        byte[] g = new byte[W * H];
        Arrays.fill(g, (byte) 240);
        assertNull(ClosedHeadFragmentJoiner.join(g, W, H, 20, a(), b()));
    }

    @Test
    public void invalidInputDoesNotJoin() {
        assertNull(ClosedHeadFragmentJoiner.join(null, W, H, 20, a(), b()));
    }

    @Test
    public void thirdIslandNeedsSameEnclosedPocketInBothPlanes() {
        byte[] plane = gray(240);
        var pocket = ClosedHeadFragmentJoiner.join(plane, W, H, 22, a(), b());
        assertNotNull(pocket);
        var remnant = new ClosedHeadFragmentJoiner.Box(69, 49, 83, 58, 76, 54);
        assertNotNull(ClosedHeadFragmentJoiner.join(plane, plane.clone(), W, H, 22, pocket, remnant));
        assertNotNull(ClosedHeadFragmentJoiner.join(plane, plane, W, H, 22, remnant, pocket));
        assertNull(ClosedHeadFragmentJoiner.join(plane, gray(55), W, H, 22, pocket, remnant));
        var outside = new ClosedHeadFragmentJoiner.Box(69, 49, 83, 62, 76, 55);
        assertNull(ClosedHeadFragmentJoiner.join(plane, plane, W, H, 22, pocket, outside));
    }

    private static byte[] smallOval(boolean up, boolean down) {
        byte[] image = new byte[W * H];
        Arrays.fill(image, (byte) 245);
        for (int y = -3; y <= 3; y++)
            for (int x = -4; x <= 4; x++) {
                double dx = x + y * .35;
                if (dx * dx / 24 + y * y / 15 <= 1) image[(50 + y) * W + x + 80] = 0;
            }
        for (int d = 0; d <= 20; d++) {
            if (down) image[(50 + d) * W + 76] = 0;
            if (up) image[(50 - d) * W + 84] = 0;
        }
        return image;
    }

    private static ClosedHeadFragmentJoiner.Box smallJoin(byte[] ink, byte[] raw) {
        var high = new ClosedHeadFragmentJoiner.Box(79, 47, 84, 50, 82, 48);
        var low = new ClosedHeadFragmentJoiner.Box(76, 51, 79, 53, 78, 52);
        return ClosedHeadFragmentJoiner.join(ink, raw, W, H, 8, high, low);
    }

    @Test public void solidDiagonalFragmentsShareOneShaftDirection() {
        for (boolean up : new boolean[] {false, true}) {
            byte[] ink = smallOval(up, !up);
            var head = smallJoin(ink, ink.clone());
            assertNotNull(head);
            assertTrue(head.filled());
            assertEquals(80, head.x(), .01);
            assertEquals(50, head.y(), .01);
        }
    }

    @Test public void independentVoicesOrAnUnverifiedCoreCannotMerge() {
        byte[] ink = smallOval(true, false);
        for (var other : new byte[][] {smallOval(false, false), smallOval(true, true), smallOval(false, true)})
            assertNull(smallJoin(ink, other));
        byte[] voice = smallOval(true, true);
        assertNull(smallJoin(voice, voice));
        assertNull(smallJoin(ink, null));
        var hollow = ink.clone();
        hollow[50 * W + 80] = (byte) 255;
        assertNull(smallJoin(ink, hollow));
        var next = ink.clone();
        next[55 * W + 81] = 0;
        assertNull(smallJoin(next, next));
    }
}
