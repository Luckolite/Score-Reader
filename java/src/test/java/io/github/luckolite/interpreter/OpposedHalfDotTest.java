// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0

package io.github.luckolite.interpreter;

import java.util.Arrays;
import java.util.List;
import org.junit.Test;

import static org.junit.Assert.assertEquals;

public final class OpposedHalfDotTest {
    private static final int WIDTH = 170, HEIGHT = 170;
    private static final float GAP = 17.25f;

    @Test public void centeredDotStaysWithTheHalfBetweenOpposedStems() throws Exception {
        assertEquals(1, dots(true, 1));
    }

    @Test public void aFollowingUpperStaccatoKeepsItsOwnerWithoutOpposedStems() throws Exception {
        assertEquals(0, dots(true, -1));
        assertEquals(0, dots(true, 0));
        assertEquals(0, dots(false, 1));
    }

    private static int dots(boolean hollow, int nextStem) throws Exception {
        var gray = new byte[WIDTH * HEIGHT];
        Arrays.fill(gray, (byte) 255);
        oval(gray, 50, 65, 11, 8, 0);
        if (hollow) oval(gray, 50, 65, 7, 4, 255);
        shaft(gray, 39, 65, 110);
        oval(gray, 72, 82, 11, 8, 0);
        if (nextStem > 0) shaft(gray, 82, 35, 82);
        else if (nextStem < 0) shaft(gray, 61, 82, 130);
        oval(gray, 73, 65, 3, 3, 0);

        var component = Class.forName(OmrScoreInterpreter.class.getName() + "$Component");
        var ctor = component.getDeclaredConstructors()[0];
        ctor.setAccessible(true);
        var head = ctor.newInstance(300, 39, 61, 57, 73, 50f, 65f);
        var next = ctor.newInstance(300, 61, 83, 74, 90, 72f, 82f);
        var method = AugmentationDotCount.class.getDeclaredMethod("countAugmentationDots",
                List.class, component, float.class, byte[].class, int.class, int.class,
                boolean.class, List.class, List.class);
        method.setAccessible(true);
        return (int) method.invoke(null, List.of(), head, GAP, gray, WIDTH, HEIGHT,
                hollow, List.of(), List.of(head, next));
    }

    private static void shaft(byte[] gray, int x, int from, int to) {
        for (int y = from; y <= to; y++)
            Arrays.fill(gray, y * WIDTH + x, y * WIDTH + x + 3, (byte) 0);
    }

    private static void oval(byte[] gray, int cx, int cy, int rx, int ry, int tone) {
        for (int y = cy - ry; y <= cy + ry; y++)
            for (int x = cx - rx; x <= cx + rx; x++)
                if (Math.pow((x - cx) / (double) rx, 2) + Math.pow((y - cy) / (double) ry, 2) <= 1)
                    gray[y * WIDTH + x] = (byte) tone;
    }
}

