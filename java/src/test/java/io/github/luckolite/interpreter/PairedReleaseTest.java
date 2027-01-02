// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import static org.junit.Assert.*;

import java.util.Arrays;
import org.junit.Test;

public class PairedReleaseTest {
    private static final int W = 120;
    private final byte[] page = new byte[W * 96];

    public PairedReleaseTest() {
        Arrays.fill(page, (byte) 248);
        for (int y = 24; y <= 72; y += 12)
            Arrays.fill(page, y * W, (y + 1) * W, (byte) 95);
    }

    private void rect(int x, int y, int w, int h) {
        for (int row=y;row<y+h;row++) Arrays.fill(page,row*W+x,row*W+x+w,(byte)65);
    }

    @Test public void shortReleaseRequiresShouldersAndClearEnds() {
        rect(58, 31, 4, 26);
        assertEquals(-1, PrintedReleaseRecovery.releaseCenter(page, W, 96, 48, 12, 60, false));
        rect(59, 33, 6, 10);
        rect(54, 50, 8, 5);
        assertEquals(59, PrintedReleaseRecovery.releaseCenter(page, W, 96, 48, 12, 60, false), 3);
        rect(57, 14, 5, 20);
        assertEquals(-1, PrintedReleaseRecovery.releaseCenter(page, W, 96, 48, 12, 60, false));
    }

    @Test public void halfRestPlateMustSitOnTheMiddleRule() {
        rect(52, 42, 16, 6);
        assertEquals(59, PrintedReleaseRecovery.releaseCenter(page, W, 96, 48, 12, 60, true), 2);
        assertEquals(-1, PrintedReleaseRecovery.releaseCenter(page, W, 96, 48, 12, 60, false));
        rect(52, 48, 16, 9);
        assertEquals(-1, PrintedReleaseRecovery.releaseCenter(page, W, 96, 48, 12, 60, true));
    }
}
