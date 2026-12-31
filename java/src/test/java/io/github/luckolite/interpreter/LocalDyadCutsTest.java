// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.Arrays;
import java.util.IdentityHashMap;
import java.util.List;
import org.junit.Test;
import static org.junit.Assert.*;

public final class LocalDyadCutsTest {
    private static final int W = 144, H = 156;

    private static byte[] stroke(int count, boolean beam) {
        var ink = new byte[W * H];
        Arrays.fill(ink, (byte) 240);
        for (int y = 24; y <= 106; y++)
            Arrays.fill(ink, y*W+68, y*W+71, (byte) 148);
        for (int center : new int[]{76, 106}) {
            for (int dy = -7; dy <= 7; dy++)
                for (int dx = -10; dx <= 10; dx++)
                    if (dx*dx+2*dy*dy <= 100) ink[(center+dy)*W+61+dx] = 26;
        }
        for (int i = 0; i < count; i++) {
            for (int x = beam ? -29 : -10; x <= (beam ? 29 : 10); x++)
                for (int y = -3; y <= 3; y++)
                    ink[(40+i*12+y-Math.round(x*.5f))*W+69+x] = 24;
        }
        return ink;
    }

    private static void check(byte[] prepared, byte[] original, boolean expect, boolean pinned) throws Exception {
        check(prepared, original, expect, pinned, 15);
    }

    private static void check(byte[] prepared, byte[] original, boolean expect, boolean pinned,
            int lowerHeight) throws Exception {
        var type = Class.forName(OmrScoreInterpreter.class.getName() + "$Component");
        var constructor = type.getDeclaredConstructor(int.class, int.class, int.class, int.class,
                int.class, float.class, float.class);
        constructor.setAccessible(true);
        var upper = constructor.newInstance(216, 51, 71, 69, 83, 61f, 76f);
        var lower = constructor.newInstance(216, 51, 70, 106 - lowerHeight / 2, 105 + (lowerHeight + 1) / 2, 61f, 106f);
        var tip = constructor.newInstance(32, 73, 78, 33, 41, 75f, 37f);
        var offStem = constructor.newInstance(32, 46, 51, 33, 41, 49f, 37f);
        var heads = (Object[]) java.lang.reflect.Array.newInstance(type,4);
        heads[0] = offStem;
        heads[1] = tip;
        heads[2] = upper;
        heads[3] = lower;
        var method = OmrScoreInterpreter.class.getDeclaredMethod("localDyadCuts", heads.getClass(),
                java.util.Map.class, List.class, byte[].class, byte[].class, byte[].class, int.class, int.class);
        method.setAccessible(true);
        var owners = new IdentityHashMap<Object,Integer>();
        if (pinned) owners.put(upper,-1);
        var removed = new java.util.ArrayList<>();
        method.invoke(null, heads, owners, removed, new byte[W*H], prepared, original, W, H);
        assertEquals(expect, owners.containsKey(lower));
        assertEquals(expect, removed.contains(tip));
        assertFalse(removed.contains(offStem));
        assertEquals(expect ? 2 : pinned ? 1 : 0, owners.size());
        if (pinned) assertEquals(Integer.valueOf(-1), owners.get(upper));
    }

    @Test public void bothCutsAndSharedShaftCanCrossANominalRowBoundary() throws Exception {
        check(stroke(2,false), stroke(2,false), true, false);
        check(stroke(2,false), stroke(2,false), false, true);
    }

    @Test public void roundThePixelHeightAtTheLocalScaleWithoutAdmittingTallerMasks() throws Exception {
        check(stroke(2,false), stroke(2,false), true, false, 20);
        check(stroke(2,false), stroke(2,false), false, false, 21);
    }

    @Test public void rejectBeamContinuationMissingCutAndInterruptedShaft() throws Exception {
        check(stroke(2,true), stroke(2,true), false, false);
        check(stroke(2,false), stroke(1,false), false, false);
        check(stroke(0,false), stroke(2,false), false, false);
        var source = stroke(2,false);
        Arrays.fill(source, 86*W, 97*W, (byte) 244);
        check(stroke(2,false), source, false, false);
    }
}
