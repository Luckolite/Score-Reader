// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.util.Arrays;
import org.junit.Test;

public final class PairedGraceSlashInkTest {
    private static final int WIDTH = 150, HEIGHT = 118;
    private static final int[] FIRST = {65, 49, -1};
    private static final int[] LAST = {87, 52, -1};

    @Test
    public void provedSeparateSlashSticksOutOnBothSidesOfTheLeadingShaft() {
        byte[] unslashed = base();
        byte[] bothWings = unslashed.clone();
        slash(bothWings, -6, 10);
        byte[] leftWing = unslashed.clone();
        slash(leftWing, -6, 3);
        byte[] rightWing = unslashed.clone();
        slash(rightWing, 0, 10);

        assertTrue(proves(bothWings, bothWings.clone()));
        assertFalse(proves(unslashed, unslashed.clone()));
        assertFalse(proves(leftWing, leftWing.clone()));
        assertFalse(proves(rightWing, rightWing.clone()));
        assertFalse(proves(bothWings, unslashed));
        byte[] tightTriple = base(3, 6);
        assertFalse(proves(tightTriple, tightTriple.clone()));
        slash(tightTriple, -6, 3);
        assertFalse(proves(tightTriple, tightTriple.clone()));
    }

    private static boolean proves(byte[] prepared, byte[] original) {
        return SlashedGraceFlagInk.crossesFirstPairedUpstem(
                prepared, original, WIDTH, HEIGHT, FIRST, LAST, 15);
    }

    private static byte[] base() {
        return base(2, 7);
    }

    private static byte[] base(int beams, int separation) {
        byte[] ink = new byte[WIDTH * HEIGHT];
        Arrays.fill(ink, (byte) 255);
        for (int x = FIRST[0]; x <= LAST[0]; x++) {
            int top = FIRST[1] + Math.round((x - FIRST[0]) * 3f / 22);
            for (int y = top; y < top + 4; y++)
                for (int beam = 0; beam < beams; beam++)
                    ink[(y + beam * separation) * WIDTH + x] = 0;
        }
        for (int y = FIRST[1]; y <= 78; y++)
            ink[y * WIDTH + FIRST[0]] = 0;
        for (int y = LAST[1]; y <= 84; y++)
            ink[y * WIDTH + LAST[0]] = 0;
        return ink;
    }

    private static void slash(byte[] ink, int from, int to) {
        for (int dx = from; dx <= to; dx++) {
            int row = Math.round(53 - dx * .76f);
            int column = FIRST[0] + dx;
            ink[row * WIDTH + column] = 0;
            ink[(row + 1) * WIDTH + column] = 0;
        }
    }
}
