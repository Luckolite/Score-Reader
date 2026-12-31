// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.List;
import org.junit.Test;
import static org.junit.Assert.*;

/** An original rising beamed run with an articulation under the next head. */
public class StaccatoBelowNeighborTest {
    private static final float GAP = 16f;

    private Object component(int x, int y) throws Exception {
        return component(x, y, 5);
    }

    private Object component(int x, int y, int halfWidth) throws Exception {
        var type = Class.forName(OmrScoreInterpreter.class.getName() + "$Component");
        var ctor = type.getDeclaredConstructors()[0];
        ctor.setAccessible(true);
        return ctor.newInstance(60, x - halfWidth, x + halfWidth, y - 5, y + 5, (float) x, (float) y);
    }

    private boolean staccato(Object dot, Object current, List<?> heads) throws Exception {
        return staccato(dot, current, heads, null, 0);
    }

    private boolean staccato(Object dot, Object current, List<?> heads, byte[] raster, int size)
            throws Exception {
        var type = current.getClass();
        var method =
                OmrScoreInterpreter.class.getDeclaredMethod(
                        "staccatoAtNextHead", type, type, List.class, float.class,
                        byte[].class, int.class, int.class, boolean.class);
        method.setAccessible(true);
        return (boolean) method.invoke(null, dot, current, heads, GAP, raster, size, size, false);
    }

    @Test
    public void dotDirectlyBelowNextRisingHeadIsItsStaccato() throws Exception {
        var current = component(100, 100);
        var next = component(125, 94);
        var dot = component(125, 109);
        assertTrue(staccato(dot, current, List.of(current, next)));
        assertFalse(staccato(dot, current, List.of(current)));
    }

    @Test
    public void ordinaryDurationDotBesideHeadRemains() throws Exception {
        var current = component(100, 100);
        var next = component(140, 100);
        var dot = component(119, 100);
        assertFalse(staccato(dot, current, List.of(current, next)));
    }

    @Test
    public void closeDotAtSameHeightAsNextHeadRemains() throws Exception {
        var current = component(100, 100);
        var next = component(125, 100);
        var dot = component(125, 100);
        assertFalse(staccato(dot, current, List.of(current, next)));
    }

    @Test
    public void dotWithinNextChordsUpstemSpanBelongsToTheEarlierHead() throws Exception {
        int size = 160;
        byte[] raster = new byte[size * size];
        java.util.Arrays.fill(raster, (byte) 255);
        for (int row = 83; row <= 123; row++) raster[row * size + 133] = 0;
        var current = component(103, 100, 10);
        var upper = component(124, 83, 10);
        var lower = component(124, 123, 10);
        var dot = component(125, 108, 2);
        assertFalse(staccato(dot, current, List.of(current, upper, lower), raster, size));
        assertTrue(staccato(dot, current, List.of(current, lower), raster, size));
        raster[101 * size + 133] = (byte) 255;
        assertTrue(staccato(dot, current, List.of(current, upper, lower), raster, size));
    }
    @Test public void centeredMarkBelongsToFollowingAttackBesideChord() throws Exception {
        var low = component(60, 100, 9);
        var middle = component(90, 76, 9);
        var high = component(90, 28, 9);
        var dot = component(89, 90, 3);
        assertTrue(staccato(dot, low, List.of(low, middle, high)));
        assertFalse(staccato(dot, low, List.of(low, middle)));
        assertFalse(staccato(component(76, 90, 3), low, List.of(low, middle, high)));
        assertFalse(staccato(dot, low, List.of(low, middle, high, component(90, 132, 9))));
        var next = component(122, 108, 9);
        assertTrue(staccato(component(122, 85, 3), middle, List.of(high, middle, next)));
    }

}
