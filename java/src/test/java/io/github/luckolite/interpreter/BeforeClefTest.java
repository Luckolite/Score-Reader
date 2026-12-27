// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.Arrays;
import java.util.List;
import org.junit.Test;
import static org.junit.Assert.*;

public class BeforeClefTest {
    private static final int W = 1440, H = 224;
    private final byte[] labels = new byte[W * H], ink = new byte[W * H];

    public BeforeClefTest() {
        Arrays.fill(ink, (byte)244);
        for (int y = 52; y < 148; y++) ink[y * W + 255] = 60;
        mark(84, 60, 50, 38, 5);
        mark(260, 50, 14, 35, 3);
        mark(310, 65, 20, 28, 3);
    }

    private void mark(int x, int y, int w, int h, int tag) {
        for (int i = y; i < y + h; i++)
            Arrays.fill(labels, i * W + x, i * W + x + w, (byte)tag);
    }

    private boolean caption() {
        return RuledStripDividers.captionBeforeClef(labels, ink, W, H, 52, 16, 0,
                List.of(40,255,590,930,1340));
    }

    @Test public void bothClefAndLongBraceAreRequired() {
        assertTrue(caption());
        Arrays.fill(ink, 116 * W, ink.length, (byte)244);
        assertFalse(caption());
    }

    @Test public void centeredRestRetainsPreviousMeasure() {
        mark(160, 74, 10, 16, 1);
        assertFalse(caption());
    }

    @Test public void stemAndHeadKeepPickupBeforeClefChange() {
        mark(172, 58, 6, 43, 1);
        mark(163, 95, 12, 10, 2);
        assertFalse(caption());
    }

    @Test public void isolatedClefIsInsufficient() {
        mark(310, 65, 20, 28, 0);
        assertFalse(caption());
    }
}
