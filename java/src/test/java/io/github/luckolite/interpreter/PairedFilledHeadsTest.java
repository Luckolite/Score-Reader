// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.util.Arrays;
import org.junit.Test;

public class PairedFilledHeadsTest {
    private static boolean paired(int direction, boolean open, boolean block) throws Exception {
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
        var type = Class.forName(OmrScoreInterpreter.class.getName() + "$Component");
        var constructor = type.getDeclaredConstructors()[0];
        constructor.setAccessible(true);
        var stack = constructor.newInstance(area, 79, 101, 70, 103, 90f, 86.5f);
        var top = constructor.newInstance(area / 2, 79, 101, 70, 86, 90f, 78f);
        var bottom = constructor.newInstance(area / 2, 79, 101, 87, 103, 90f, 95f);
        var method = OmrScoreInterpreter.class.getDeclaredMethod("pairedFilledHeads",
                byte[].class, byte[].class, int.class, int.class, type, type, type, float.class);
        method.setAccessible(true);
        return (boolean) method.invoke(null, labels, gray, w, h, stack, top, bottom, 16f);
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
}
