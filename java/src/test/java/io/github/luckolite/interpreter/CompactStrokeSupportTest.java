// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.Arrays;
import org.junit.Test;
import static org.junit.Assert.*;

public class CompactStrokeSupportTest {
    private static final int W = 96, H = 72;

    private static byte[] paper() {
        byte[] ink = new byte[W * H];
        Arrays.fill(ink, (byte) 255);
        return ink;
    }

    @Test public void clippedMaskCannotShrinkFullPrintedChordHead() {
        for (int gap : new int[]{6, 8, 10}) {
            byte[] ink = paper();
            for (int y = 0; y < H; y++) {
                ink[y * W + 48 + gap / 2] = 0;
                for (int x = 0; x < W; x++)
                    if (Math.hypot((x - 48) / .45, (y - 36) / .36) <= gap)
                        ink[y * W + x] = 0;
            }
            assertFalse(LedgerSpaceOwnership.fullGraceCandidateInk(ink, W, H, 48, 36, gap));
            for (int y = 0; y < H; y++)
                for (int x = 0; x < W; x++)
                    if (Math.hypot((x - 48) / .67, (y - 36) / .54) <= gap)
                        ink[y * W + x] = 0;
            assertTrue(LedgerSpaceOwnership.fullGraceCandidateInk(ink, W, H, 48, 36, gap));
            assertFalse(LedgerSpaceOwnership.fullGraceCandidateInk(ink, W, H, 0, 36, gap));
        }
    }

    @Test public void jumpingToAnotherRowIsNotACurvedShoulder() {
        float[] samples = new float[50];
        for (int i = 0; i < samples.length; i++) {
            float t = (i + .5f) / samples.length;
            samples[i] = Math.round(32 + 3 * 4 * t * (1 - t));
        }
        assertFalse(TieArcBranchInk.changesStroke(paper(), W, 30, 49, samples, 7));
        Arrays.fill(samples, 9, 39, 37);
        assertTrue(TieArcBranchInk.changesStroke(paper(), W, 30, 49, samples, 7));
    }

    @Test public void aSubspaceTraceNeedsIndependentThinInk() {
        byte[] ink = paper();
        float[] samples = new float[50];
        for (int i = 0; i < samples.length; i++) {
            int x = Math.round((i + .5f) * 5 / samples.length);
            int y = 32 + Math.min(x, 5 - x);
            ink[y * W + 30 + x] = 0;
            samples[i] = y;
        }
        assertFalse(TieArcBranchInk.changesStroke(ink, W, 30, 35, samples, 6));
        for (int y = 29; y <= 36; y++) Arrays.fill(ink, y * W + 30, y * W + 34, (byte) 0);
        assertTrue(TieArcBranchInk.changesStroke(ink, W, 30, 35, samples, 6));
    }
}
