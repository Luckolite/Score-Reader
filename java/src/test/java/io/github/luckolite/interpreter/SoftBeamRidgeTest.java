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

    @Test public void secondLedgerAttackNeedsContinuousShaftAndTwoSidedBeams() {
        byte[] ink = new byte[W * H];
        Arrays.fill(ink, (byte) 245);
        for (int y = 94; y <= 106; y++) Arrays.fill(ink, y*W+88, y*W+113, (byte) 40);
        for (int y = 115; y <= 117; y++) Arrays.fill(ink, y*W+87, y*W+114, (byte) 155);
        for (int y = 100; y < 181; y++) ink[y*W+91] = 70;
        for (int y : new int[]{174, 186}) Arrays.fill(ink, y*W+73, y*W+110, (byte) 30);
        assertEquals(true, CrossedChordRecovery.secondLedgerInRun(ink, W, H, 100, 100, 16));
        for (int y = 140; y < 160; y++) ink[y*W+91] = (byte) 245;
        assertEquals(false, CrossedChordRecovery.secondLedgerInRun(ink, W, H, 100, 100, 16));
    }

    @Test public void sharedChordStemRequiresBothRailAndShaft() {
        byte[] ink = new byte[W * H];
        for (int d : new int[]{-1, 1}) {
            Arrays.fill(ink, (byte) 255);
            for (int k = 42; k <= 48; k++)
                Arrays.fill(ink, (HEAD - d*k)*W+60, (HEAD - d*k)*W+134, (byte) 30);
            assertEquals(false, ClosedMixedBeamClock.sharedDyadStem(
                    ink, W, H, 80, HEAD, 112, HEAD - 14, HEAD + 14, d, 16));
            for (int row = HEAD - 14; row <= HEAD + 14; row++)
                ink[row*W + 112 + d*9] = 44;
            assertEquals(true, ClosedMixedBeamClock.sharedDyadStem(
                    ink, W, H, 80, HEAD, 112, HEAD - 14, HEAD + 14, d, 16));
        }
    }
}
