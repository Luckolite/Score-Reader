// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;

import java.util.Arrays;
import org.junit.Test;

public class LedgerTouchBoundsTest {
    @Test public void downstemNearPageTopCannotProveACroppedTouch() {
        int w = 120, h = 144, x = 60, y = 16, gap = 20;
        byte[] ink = new byte[w * h];
        Arrays.fill(ink, (byte) 255);
        for (int row = 0; row < 100; row++)
            Arrays.fill(ink, row * w + 47, row * w + 50, (byte) 0);
        var shafts = PrintedBeamShafts.at(ink, w, h, x, y, gap, new PrintedBeamShafts.Budget(150_000));
        assertEquals(1, shafts.size());
        assertEquals(1, shafts.get(0).direction());
        assertFalse(ArtificialHarmonics.beamedLedgerFourth(new byte[ink.length], ink, ink.clone(),
                w, h, x, y, gap));
    }
}
