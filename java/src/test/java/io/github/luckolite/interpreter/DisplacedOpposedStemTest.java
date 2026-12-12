// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.Arrays;
import java.util.List;
import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

public final class DisplacedOpposedStemTest {
    private static final int SIZE = 160;

    @Test public void opposedStemsOwnTheSlightlyDisplacedHeads() throws Exception {
        assertEquals(1, lowerShaft(7, true)[2]);
        assertEquals(1, lowerShaft(0, true)[2]);
        assertNull(lowerShaft(10, true));
        assertNull(lowerShaft(-7, true));
        assertNull(lowerShaft(7, false));
    }

    private static int[] lowerShaft(int offset, boolean lowerInk) throws Exception {
        byte[] gray = new byte[SIZE * SIZE];
        Arrays.fill(gray, (byte) 255);
        int lower = 70, upper = lower + offset;
        shaft(gray, upper + 11, 24, 70);
        if (lowerInk) shaft(gray, lower - 11, 87, 131);
        var type = Class.forName(OmrScoreInterpreter.class.getName() + "$Component");
        var ctor = type.getDeclaredConstructors()[0];
        ctor.setAccessible(true);
        var upperHead = ctor.newInstance(315, upper - 11, upper + 11, 62, 78, (float) upper, 70f);
        var lowerHead = ctor.newInstance(315, lower - 11, lower + 11, 79, 95, (float) lower, 87f);
        var probe = OmrScoreInterpreter.class.getDeclaredMethod("opposingVoiceStem",
                byte[].class, int.class, int.class, type, float.class, List.class);
        probe.setAccessible(true);
        return (int[]) probe.invoke(null, gray, SIZE, SIZE, lowerHead, 17f,
                List.of(upperHead, lowerHead));
    }

    private static void shaft(byte[] gray, int x, int first, int last) {
        for (int y = first; y <= last; y++) gray[y * SIZE + x] = 0;
    }

    @Test public void bareTerminalKeepsAnOpposedDownstemSeparateFromNearbyInk() throws Exception {
        byte[] gray = new byte[SIZE * SIZE];
        Arrays.fill(gray, (byte) 255);
        shaft(gray, 60, 87, 131);
        for (int y = 105; y <= 121; y++)
            Arrays.fill(gray, y * SIZE + 75, y * SIZE + 96, (byte) 0);
        var method = OmrScoreInterpreter.class.getDeclaredMethod("bareShortTerminal",
                byte[].class, int.class, int.class, int[].class, float.class);
        method.setAccessible(true);
        var stem = new int[] {60, 131, 1};
        assertTrue((boolean) method.invoke(null, gray, SIZE, SIZE, stem, 17f));
        for (int y = 126; y <= 131; y++)
            Arrays.fill(gray, y * SIZE + 60, y * SIZE + 70, (byte) 0);
        assertFalse((boolean) method.invoke(null, gray, SIZE, SIZE, stem, 17f));
    }
}
