// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.Arrays;
import org.junit.Test;
import static org.junit.Assert.*;

public class SlopedUpstemTest {
    private static final int WIDTH = 100, HEIGHT = 96;

    private byte[] ink(float slope, int shift, int radius) {
        byte[] gray = new byte[WIDTH * HEIGHT];
        Arrays.fill(gray, (byte) 215);
        for (int y = 21; y <= 72; y++) {
            int x = Math.round(48 + shift - (y - 48) * slope);
            Arrays.fill(gray, y * WIDTH + x - radius, y * WIDTH + x + radius + 1, (byte) 46);
        }
        for (int y = 24; y <= 72; y += 12)
            Arrays.fill(gray, y * WIDTH, (y + 1) * WIDTH, (byte) 60);
        return gray;
    }

    private boolean seen(byte[] source, byte[] prepared, float slope) {
        return OmrScoreInterpreter.slopedUpstem(source, prepared, WIDTH, HEIGHT,
                40, 48, 40 - slope * 24, 72, 12, slope);
    }

    @Test public void followsTheLocalNormalThroughStaffRules() {
        for (float slope : new float[]{-.14f, 0, .09f, .17f}) {
            assertTrue(seen(ink(slope, 0, 1), ink(slope, 1, 1), slope));
        }
    }
    @Test public void rejectsUnrelatedTiltAndWrongSide() {
        assertFalse(seen(ink(.17f, 0, 1), ink(.17f, 0, 1), -.17f));
        assertFalse(seen(ink(.12f, -16, 1), ink(.12f, -16, 1), .12f));
    }
    @Test public void rejectsBlankWideAndDisconnectedInk() {
        byte[] intact = ink(.12f, 0, 1);
        assertFalse(seen(intact, new byte[intact.length], .12f));
        assertFalse(seen(intact, ink(.12f, 0, 9), .12f));
        byte[] broken = intact.clone();
        Arrays.fill(broken, 54 * WIDTH, 57 * WIDTH, (byte) 215);
        assertFalse(seen(intact, broken, .12f));
        assertFalse(seen(broken, intact, .12f));
    }
    @Test public void rejectsClippedOrUnalignedColumns() {
        byte[] a = ink(.12f, 0, 1);
        assertFalse(OmrScoreInterpreter.slopedUpstem(a, a.clone(), WIDTH, HEIGHT, 40, 10, 37, 34, 12, .12f));
        assertFalse(OmrScoreInterpreter.slopedUpstem(a, a.clone(), WIDTH, HEIGHT, 40, 48, 45, 72, 12, .12f));
        assertFalse(seen(a, a, .12f));
        assertFalse(seen(a, a.clone(), Float.NaN));
    }
}
