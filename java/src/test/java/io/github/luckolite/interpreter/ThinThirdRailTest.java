// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.Arrays;
import org.junit.Test;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public final class ThinThirdRailTest {
    private static final int SIZE = 160;

    @Test public void thinStrokeBesideDoubleRailsCannotOwnAThirdBeam() throws Exception {
        assertTrue(proof(5, 8, 8));
        assertFalse(proof(8, 8, 8));
        assertFalse(proof(5, 5, 5));
        assertFalse(proof(0, 8, 8));
    }

    private static boolean proof(int third, int first, int second) throws Exception {
        byte[] gray = new byte[SIZE * SIZE];
        Arrays.fill(gray, (byte) 255);
        rail(gray, 65, first);
        rail(gray, 77, second);
        rail(gray, 91, third);
        var method = OmrScoreInterpreter.class.getDeclaredMethod("thinBesideTwoFullRails",
                byte[].class, int.class, int.class, int[].class, int[].class, float.class);
        method.setAccessible(true);
        return (boolean) method.invoke(null, gray, SIZE, SIZE,
                new int[] {42, 65, -1}, new int[] {83, 65, -1}, 17f);
    }

    private static void rail(byte[] gray, int top, int thickness) {
        for (int y = top; y < top + thickness; y++)
            Arrays.fill(gray, y * SIZE + 42, y * SIZE + 84, (byte) 0);
    }
}
