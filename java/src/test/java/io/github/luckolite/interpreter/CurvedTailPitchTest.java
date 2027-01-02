// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import static org.junit.Assert.*;
import java.util.Arrays;
import org.junit.Test;

public class CurvedTailPitchTest {
    private static final int W = 800, H = 320, FLOOR = 170, GAP = 14, X = 700;

    private static byte[] page(int bend, int lines, int stop) {
        byte[] pixels = new byte[W * H];
        Arrays.fill(pixels, (byte) 240);
        for (int x = W / 2 - 20; x < stop; x++) {
            int dx = x - W / 2;
            int floor = FLOOR + Math.round(bend * dx * dx / 2000f);
            for (int k = 0; k < lines; k++) {
                int at = (floor - k * GAP) * W + x;
                pixels[at] = 20;
                pixels[at + W] = 35;
            }
        }
        return pixels;
    }

    private static StaffLocalRules.Curl trace(byte[] a, byte[] b) {
        return new StaffLocalRules.Curl(a, b, W, H, FLOOR, GAP, 0);
    }

    @Test public void followsBendsBeyondTheNominalStaff() {
        for (int sign : new int[] {-1, 1}) {
            byte[] image = page(sign, 5, W);
            int floor = FLOOR + sign * 45;
            for (int y = floor - 6 * GAP; y < floor; y++) image[y * W + X + 6] = 0;
            var track = trace(image, image.clone());
            float[] local = track.at(X, floor - GAP, FLOOR, GAP);
            assertNotNull(local);
            assertEquals(floor, local[0], 1.2f);
            assertEquals(GAP, local[1], .3f);
            assertNull(track.at(X, floor - GAP, floor, GAP));
            assertNull(track.at(X, floor - 8 * GAP, FLOOR, GAP));
        }
    }

    @Test public void rejectsSinglePlaneOrDisagreeingEvidence() {
        byte[] image = page(1, 5, W);
        for (byte[] other : new byte[][] {image, null, page(-1, 5, W), page(1, 4, W), page(1, 5, 600)}) {
            assertNull(trace(image, other).at(X, 201, FLOOR, GAP));
            assertNull(trace(other, image).at(X, 201, FLOOR, GAP));
        }
    }

    @Test public void doesNotBridgeBlankRegionsOrFollowFlatExtrapolation() {
        byte[] image = page(1, 5, W);
        for (int y = 0; y < H; y++) Arrays.fill(image, y * W + 550, y * W + 620, (byte) 240);
        assertNull(trace(image, image.clone()).at(X, 201, FLOOR, GAP));
        byte[] flat = page(0, 5, W);
        assertNull(trace(flat, flat.clone()).at(X, FLOOR, FLOOR + 2 * GAP, GAP));
    }

    @Test public void sustainedBendSupportsOwnershipOnlyInsideObservedColumns() {
        for (int sign : new int[]{-1, 1}) {
            byte[] a = page(sign, 5, W);
            var curve = trace(a, a.clone());
            var local = curve.displaced(X, FLOOR, GAP, 0);
            assertNotNull(local);
            assertEquals(FLOOR + sign * 45, local[0], 2);
            assertNull(curve.displaced(W / 2 + 80, FLOOR, GAP, 0));
            assertNull(trace(a, page(sign, 4, W)).displaced(X, FLOOR, GAP, 0));
            assertNull(trace(a, page(sign, 5, X - 12)).displaced(X, FLOOR, GAP, 0));
        }
    }

    @Test public void bentChordBandNeedsOneThickRailOnBothPlanes() {
        byte[] a = new byte[W * H];
        Arrays.fill(a, (byte) 240);
        byte[] empty = a.clone();
        rail(a, 42, 2);
        assertFalse(band(a, a.clone()));
        rail(a, 42, 7);
        assertTrue(band(a, a.clone()));
        assertFalse(band(a, empty));
        rail(empty, 36, 7);
        assertFalse(band(a, empty));
        byte[] single = a.clone();
        rail(a, 32, 6);
        assertFalse(band(a, single));
        assertFalse(band(a, a.clone()));
    }

    private static void rail(byte[] page, int rise, int depth) {
        for (int x = X; x <= X + 32; x++) {
            int y = FLOOR + Math.round(4f * (x - X) / 32) - rise;
            for (int i = 0; i < depth; i++) page[(y+i-depth/2)*W+x] = 10;
        }
    }

    private static boolean band(byte[] a, byte[] b) {
        return StemAttachmentEvidence.singleCurvedBand(a, b, W, H, X, X + 32, FLOOR, FLOOR + 4, GAP);
    }
}
