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

    @Test public void separatedStaccatosStraddleAnAccentedRepeatedPitch() throws Exception {
        int size=180;
        var a=component(36,92,10);
        var b=component(82,92,10);
        var c=component(117,76,10);
        var mark=component(117,96,2);
        var paper=new byte[size*size];
        java.util.Arrays.fill(paper,(byte)255);
        for (int y=94;y<=98;y++) java.util.Arrays.fill(paper,y*size+115,y*size+120,(byte)0);
        assertFalse(staccato(mark,b,List.of(a,b,c),paper,size));
        for (int y=109;y<=113;y++) java.util.Arrays.fill(paper,y*size+34,y*size+39,(byte)0);
        assertTrue(staccato(mark,b,List.of(a,b,c),paper,size));
        assertFalse(staccato(component(102,96,2),b,List.of(a,b,c),paper,size));
    }
    @Test public void fourthRequiresAnotherCenteredArticulation() throws Exception {
        int size = 180;
        var a = component(70, 92, 10);
        var b = component(102, 68, 10);
        var mark = component(102, 90, 2);
        var paper = new byte[size*size];
        java.util.Arrays.fill(paper, (byte)255);
        assertFalse(staccato(mark, a, List.of(a,b), paper, size));
        for (int y=110; y<=114; y++) java.util.Arrays.fill(paper, y*size+68, y*size+73, (byte)0);
        assertTrue(staccato(mark, a, List.of(a,b), paper, size));
        assertFalse(staccato(component(97,90,2), a, List.of(a,b), paper, size));
    }

    @Test public void risingSecondRequiresAnIndependentLowerMark() throws Exception {
        int size = 144;
        var current = component(46, 80, 9);
        var next = component(77, 69, 9);
        var dot = component(78, 86, 2);
        var heads = List.of(current, next);
        var ink = new byte[size * size];
        java.util.Arrays.fill(ink, (byte) 255);
        for (int y = 84; y <= 88; y++) java.util.Arrays.fill(ink, y * size + 76, y * size + 81, (byte) 0);
        assertFalse(staccato(dot, current, heads, ink, size));
        for (int y = 101; y <= 105; y++) java.util.Arrays.fill(ink, y * size + 44, y * size + 49, (byte) 0);
        assertTrue(staccato(dot, current, heads, ink, size));
        var upper = component(52, 40, 9);
        assertFalse(staccato(dot, current, List.of(current, upper, next), ink, size));
        assertFalse(staccato(component(71, 86, 2), current, heads, ink, size));
        for (int y = 94; y <= 112; y++) ink[y * size + 46] = 0;
        assertFalse(staccato(dot, current, heads, ink, size));
    }
}
