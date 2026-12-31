// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.Arrays;
import org.junit.Test;
import static org.junit.Assert.*;

public class RuledDownstemTest {
    private static final int W = 300, H = 300, X = 154, Y = 95, STEM = 144;

    private static byte[] page(float tilt) {
        byte[] image = new byte[W * H];
        Arrays.fill(image, (byte) 223);
        for (int x = 10; x < W - 10; x++)
            for (int line = 0; line < 5; line++) {
                int middle = Y + 18 + line * 16 + Math.round(tilt * (x - X));
                for (int y = middle - 2; y <= middle + 2; y++) image[y * W + x] = 20;
            }
        for (int row = Y; row <= Y + 59; row++) image[row * W + STEM] = 10;
        return image;
    }

    private static boolean bare(byte[] prepared, byte[] source) {
        return StaffLocalRules.bareRuledDownstem(prepared, source, W, H,
                X, Y, X - 12, X + 12, Y + 102, 16, STEM, Y + 59);
    }

    @Test public void tiltedStaffCanCrossAShaftWithoutAddingSubdivisions() {
        for (float slope : new float[]{-.052f, .078f}) {
            var image = page(slope);
            assertTrue(bare(image, image.clone()));
            assertFalse(bare(image, image));
        }
    }

    @Test public void realSlashOnEitherPlaneSurvives() {
        var image = page(-.052f);
        var marked = image.clone();
        for (int dx = -14; dx <= 14; dx++) {
            int row = Y + 42 - Math.round(dx * .28f);
            for (int d = -2; d <= 2; d++) marked[(row + d) * W + STEM + dx] = 0;
        }
        assertFalse(bare(image, marked));
        assertFalse(bare(marked, image));
    }

    @Test public void terminalBeamAndFlagSurvive() {
        var image = page(.078f);
        for (int reach : new int[]{16, 65}) {
            var beam = image.clone();
            for (int row = Y + 53; row <= Y + 59; row++)
                Arrays.fill(beam, row * W + STEM, row * W + STEM + reach, (byte)0);
            assertFalse(bare(beam, beam.clone()));
        }
    }

    private static boolean crossing(byte[] prepared, byte[] source) {
        return StaffLocalRules.crossingOnly(prepared, source, W, H, X, Y, 16, 9, STEM,
                Y+57, new int[] {1, 1, Y+41, STEM, Y+57, 1});
    }

    @Test public void aRuleCrossingAndRearBlotDoNotAddFlags() {
        for (float slope : new float[] {-.20f, .24f}) {
            byte[] ink = new byte[W*H];
            Arrays.fill(ink, (byte)225);
            for (int col = STEM-45; col <= STEM+45; col++) {
                for (int k = 0; k < 5; k++) {
                    int mid = Y+8+16*k+Math.round(slope*(col-STEM));
                    for (int row = mid-2; row <= mid+2; row++) ink[row*W+col] = 20;
                }
            }
            for (int row = Y; row <= Y+57; row++) ink[row*W+STEM] = 20;
            for (int row = Y+40; row <= Y+45; row++)
                Arrays.fill(ink, row*W+STEM-9, row*W+STEM, (byte)15);
            assertTrue(crossing(ink, ink.clone()));
            assertFalse(crossing(ink, ink));
            for (int end : new int[] {41, 56}) {
                byte[] marked = ink.clone();
                for (int dx = -16; dx <= 16; dx++) {
                    int mid = Y+end-Math.round(.32f*dx);
                    for (int row = mid-3; row <= mid+3; row++) marked[row*W+STEM+dx] = 0;
                }
                assertFalse(crossing(ink, marked));
                assertFalse(crossing(marked, ink));
            }
        }
    }

    private static boolean secondLedger(byte[] ink) {
        return StaffLocalRules.bareSecondLedger(ink, W, H, X, Y, 16, STEM, Y+59, new int[]{0, 0});
    }

    @Test public void aSeparatedShortLedgerAndThinStaffRulesLeaveTheQuarterIntact() {
        byte[] ink = new byte[W*H];
        Arrays.fill(ink, (byte) 224);
        for (int k = 0; k < 5; k++) {
            int line = Y+35+k*16;
            for (int row = line-2; row <= line+2; row++)
                Arrays.fill(ink, W*row+X-60, W*row+X+60, (byte)25);
        }
        for (int row = Y; row <= Y+59; row++) ink[row*W+STEM] = 20;
        assertFalse(secondLedger(ink));
        for (int row = Y+15; row <= Y+20; row++)
            Arrays.fill(ink, W*row+X-17, W*row+X+18, (byte)20);
        assertTrue(secondLedger(ink));
        for (int side : new int[]{-1, 1}) {
            var beamed = ink.clone();
            for (int row = Y+48; row <= Y+56; row++)
                for (int dx = 0; dx < 54; dx++) beamed[row*W+STEM+side*dx] = 15;
            assertFalse(secondLedger(beamed));
        }
        var stroke = ink.clone();
        for (int dx = -18; dx <= 18; dx++) {
            int row = Y+43-Math.round(.23f*dx);
            for (int dy = -2; dy <= 2; dy++) stroke[(row+dy)*W+STEM+dx] = 10;
        }
        assertFalse(secondLedger(stroke));
        assertFalse(StaffLocalRules.bareSecondLedger(ink, W, H, X, H-3, 16, STEM, Y+59, new int[]{0, 0}));
    }
}
