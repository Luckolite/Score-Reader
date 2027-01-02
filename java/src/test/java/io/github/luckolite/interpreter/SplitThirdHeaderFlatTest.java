// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.Arrays;
import java.util.List;
import org.junit.Test;
import static org.junit.Assert.*;

/** An original three-flat header split between signature and note masks. */
public final class SplitThirdHeaderFlatTest {
    private static final int W = 640, H = 200;
    private static final Class<?> PART;
    private static final java.lang.reflect.Constructor<?> CTOR;
    private static final java.lang.reflect.Method OWNS;

    static {
        try {
            PART = Class.forName(OmrScoreInterpreter.class.getName() + "$Component");
            CTOR = PART.getDeclaredConstructors()[0];
            CTOR.setAccessible(true);
            OWNS = FragmentedHeadRecovery.class.getDeclaredMethod("splitThirdHeaderFlat", byte[].class,
                    byte[].class, int.class, int.class, PART, OmrScoreInterpreter.Staff.class,
                    List.class, List.class);
            OWNS.setAccessible(true);
        } catch (ReflectiveOperationException e) {
            throw new ExceptionInInitializerError(e);
        }
    }

    private static Object part(int left, int top, int right, int bottom) throws Exception {
        return CTOR.newInstance((right-left+1)*(bottom-top+1)/2, left, right, top, bottom,
                (left+right)*.5f, (top+bottom)*.5f);
    }

    private static void flat(byte[] ink, int left, int top) {
        for (int y = 0; y <= 40; y++)
            Arrays.fill(ink, (top+y)*W+left, (top+y)*W+left+3, (byte) 24);
        for (int dx = 1; dx <= 15; dx++) {
            int upper = 22 + (dx-6)*(dx-6)/12;
            int lower = 40 - (dx*3)/4;
            for (int dy = -1; dy <= 1; dy++) {
                ink[(top+upper+dy)*W+left+dx] = 24;
                ink[(top+lower+dy)*W+left+dx] = 24;
            }
        }
    }

    private static byte[] ink(boolean terminal) {
        byte[] pixels = new byte[W*H];
        Arrays.fill(pixels, (byte) 244);
        flat(pixels, 100, 68);
        flat(pixels, 120, 44);
        if (terminal) flat(pixels, 140, 76);
        return pixels;
    }

    private static boolean owns(byte[] raw, boolean clef, boolean prefix, int edge, int x) throws Exception {
        var parts = new java.util.ArrayList<>();
        if (clef) parts.add(part(42, 32, 84, 162));
        if (prefix) parts.add(part(100, 68, 115, 108));
        parts.add(part(120, 44, 135, 84));
        parts.add(part(140, 76, 144, 92));
        parts.add(part(140, 99, 146, 116));
        return OWNS.invoke(null, ink(true), raw, W, H, part(x, 98, x+9, 110),
                new OmrScoreInterpreter.Staff(64, 128, 16),
                List.of(new MeasureRegion((float)edge/W, .9f, .1f, .9f)), parts) != null;
    }

    @Test public void bowlBelongsToHeaderAcrossMeasureEdge() throws Exception {
        assertTrue(owns(ink(true), true, true, 148, 146));
    }

    @Test public void preservesIndependentAttackAndRequiresCompleteHeader() throws Exception {
        assertFalse(owns(ink(false), true, true, 148, 146));
        assertFalse(owns(ink(true), false, true, 148, 146));
        assertFalse(owns(ink(true), true, false, 148, 146));
        assertFalse(owns(ink(true), true, true, 110, 146));
        assertFalse(owns(ink(true), true, true, 169, 165));
    }
}
