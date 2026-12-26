// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.Arrays;
import org.junit.Test;
import static org.junit.Assert.assertEquals;

public class CompactLedgerMaskTest {
    private static final int WIDTH = 240, HEIGHT = 200, X = 120, Y = 60;

    @Test public void ledgerCrossingBothLobesSettlesTheRoundingBoundary() throws Exception {
        for (int gap : new int[] {12, 16, 20}) {
            byte[] ink = plate(gap, true, false);
            assertEquals(10, read(ink, ink.clone(), gap));
            assertEquals(11, read(ink, plate(gap, false, false), gap));
            assertEquals(11, read(ink, plate(gap, true, true), gap));
        }
    }

    private static byte[] plate(int gap, boolean lowerBody, boolean longStroke) {
        byte[] gray = new byte[WIDTH * HEIGHT];
        Arrays.fill(gray, (byte) 250);
        int wing = longStroke ? gap * 3 : Math.round(1.4f * gap);
        for (int y = Y - 1; y <= Y + 1; y++)
            Arrays.fill(gray, y * WIDTH + X - wing, y * WIDTH + X + wing + 1, (byte) 76);
        for (int y = Y - gap / 2; y <= Y + gap / 3; y++) {
            int half = lowerBody || y <= Y ? gap / 3 : 1;
            Arrays.fill(gray, y * WIDTH + X - half, y * WIDTH + X + half + 1, (byte) 82);
        }
        return gray;
    }

    private static int read(byte[] gray, byte[] raw, int gap) throws Exception {
        Class<?> component = Class.forName(OmrScoreInterpreter.class.getName() + "$Component");
        var ctor = component.getDeclaredConstructor(int.class, int.class, int.class, int.class,
                int.class, float.class, float.class);
        ctor.setAccessible(true);
        var head = ctor.newInstance(48, X - gap / 4, X + gap / 4, Y - gap / 2, Y + 1,
                (float) X, Y - .20f * gap);
        var method = OmrScoreInterpreter.class.getDeclaredMethod("printedPitchStep",
                byte[].class, byte[].class, int.class, int.class, component, float.class, float.class);
        method.setAccessible(true);
        return (int) method.invoke(null, gray, raw, WIDTH, HEIGHT, head, Y + 5.06f * gap, (float) gap);
    }
}
