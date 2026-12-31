// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import static org.junit.Assert.assertEquals;
import java.util.Arrays;
import org.junit.Test;

public class SoftBeamRidgeTest {
    private static final int W = 220, H = 430, HEAD = 226;

    @Test public void railRidgeRejectsSolidBeamAndMirrorsInBothDirections() {
        byte[] ink = new byte[W * H];
        Arrays.fill(ink, (byte) 255);
        for (int d : new int[]{1, -1}) {
            for (int k = 37; k <= 54; k++)
                Arrays.fill(ink, (HEAD - d*k)*W+95, (HEAD - d*k)*W+106, (byte) 38);
            assertEquals(false, ClosedMixedBeamClock.pairedStripe(ink, W, H, 100, HEAD, d, 15, true));
            for (int k = 44; k <= 47; k++)
                Arrays.fill(ink, (HEAD - d*k)*W+95, (HEAD - d*k)*W+106, (byte) 78);
            assertEquals(true, ClosedMixedBeamClock.pairedStripe(ink, W, H, 100, HEAD, d, 15, true));
        }
    }
}
