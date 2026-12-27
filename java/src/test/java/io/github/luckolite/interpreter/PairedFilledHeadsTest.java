// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.util.Arrays;
import org.junit.Test;

public class PairedFilledHeadsTest {
    private static boolean paired(int direction, boolean open, boolean block) throws Exception {
        return paired(direction, open, block, 0, 0);
    }

    private static boolean paired(int direction, boolean open, boolean block, int tipLabels, int tipInk)
            throws Exception {
        int w = 180, h = 200;
        byte[] gray = new byte[w * h], labels = new byte[w * h];
        Arrays.fill(gray, (byte) 255);
        int area = 0;
        for (int y = 70; y <= 103; y++) {
            int radius = block ? 11 : 11 - Math.max(0, Math.abs((y - 70) % 17 - 8) - 2);
            for (int x = 90 - radius; x <= 90 + radius; x++) {
                labels[y * w + x] = OmrMeasurePostProcessor.NOTEHEAD;
                if (!open || Math.abs(x - 90) > 4 || Math.abs(y - 78) > 3)
                    gray[y * w + x] = 0;
                area++;
            }
        }
        if (direction != 0)
            for (int t = -8; t <= 62; t++)
                gray[(86 + t * direction) * w + 90 - direction * 11] = 0;
        int first = tipLabels == 0 ? 70 : 69;
        int last = tipLabels == 0 ? 103 : 104;
        if (tipLabels > 0) {
            for (int y : new int[] {first, last}) {
                int x = y * w + 90;
                Arrays.fill(labels, x - tipLabels / 2, x - tipLabels / 2 + tipLabels, OmrMeasurePostProcessor.NOTEHEAD);
                Arrays.fill(gray, x - tipInk / 2, x - tipInk / 2 + tipInk, (byte) 20);
                area += tipLabels;
            }
        }
        var type = Class.forName(OmrScoreInterpreter.class.getName() + "$Component");
        var constructor = type.getDeclaredConstructors()[0];
        constructor.setAccessible(true);
        var stack = constructor.newInstance(area, 79, 101, first, last, 90f, 86.5f);
        var top = constructor.newInstance(area / 2, 79, 101, first, 86, 90f, 78f);
        var bottom = constructor.newInstance(area / 2, 79, 101, 87, last, 90f, 95f);
        var method = OmrScoreInterpreter.class.getDeclaredMethod("pairedFilledHeads",
                byte[].class, byte[].class, int.class, int.class, type, type, type, float.class);
        method.setAccessible(true);
        return (boolean) method.invoke(null, labels, gray, w, h, stack, top, bottom, tipLabels == 0 ? 16f : 14f);
    }

    @Test public void bothStemDirectionsAllowTouchingThirds() throws Exception {
        assertTrue(paired(-1, false, false));
        assertTrue(paired(1, false, false));
    }

    @Test public void unsupportedInkHollowCoresAndBlocksStayIntact() throws Exception {
        assertFalse(paired(0, false, false));
        assertFalse(paired(-1, true, false));
        assertFalse(paired(1, false, true));
    }

    @Test public void sparseTipsDoNotHideTwoFilledCores() throws Exception {
        for (int stem : new int[] {-1, 1}) {
            assertTrue(paired(stem, false, false, 2, 2));
            assertFalse(paired(stem, false, false, 2, 12));
            assertFalse(paired(stem, false, false, 8, 2));
            assertFalse(paired(stem, true, false, 2, 2));
            assertFalse(paired(stem, false, true, 2, 2));
        }
        assertFalse(paired(0, false, false, 2, 2));
    }
}
