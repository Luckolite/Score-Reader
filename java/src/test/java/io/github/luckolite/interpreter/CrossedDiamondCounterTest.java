// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.Arrays;
import org.junit.Test;
import static org.junit.Assert.*;

public class CrossedDiamondCounterTest {
    private static byte[] shape(boolean rule, boolean filled, boolean cut) {
        byte[] image = new byte[128 * 128];
        Arrays.fill(image, (byte) 255);
        for (int y = -12; y <= 12; y++) {
            for (int x = -32; x <= 32; x++) {
                int r = Math.abs(y) + Math.abs(x);
                if (rule && Math.abs(y) <= 1
                        || r <= 11 && (filled || r >= 9) && !(cut && x > 0 && y < 0))
                    image[(64 + y) * 128 + 64 + x] = 0;
            }
        }
        return image;
    }

    private static boolean seen(byte[] image, int direction) {
        return ArtificialHarmonics.shaftCrossedDiamond(image, 128, 128, 62.5f, 65.5f,
                16, 64 + direction * 10, direction, true);
    }

    @Test public void retainsRuleCrossingAtOffsetCentres() {
        for (int direction : new int[]{-1, 1}) {
            assertTrue(seen(shape(true, false, false), direction));
            assertFalse(seen(shape(false, false, false), direction));
            assertFalse(seen(shape(true, true, false), direction));
            assertFalse(seen(shape(true, false, true), direction));
        }
    }
}
