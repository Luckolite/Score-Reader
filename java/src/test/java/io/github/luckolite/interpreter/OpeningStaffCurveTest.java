// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.Arrays;
import java.util.List;
import org.junit.Test;
import static org.junit.Assert.*;

public class OpeningStaffCurveTest {
    private static final int W = 2000, H = 260;
    private static byte[] rules(int bend, int lines) {
        byte[] ink = new byte[W * H];
        Arrays.fill(ink, (byte) 255);
        for (int x = 0; x < W; x++) {
            int floor = 160 + Math.round(Math.max(0, 600-x)*bend*.06f);
            for (int i = 0; i < lines; i++) {
                int k = (floor - i*20)*W + x;
                ink[k] = ink[k+W] = 0;
            }
        }
        return ink;
    }
    private static StaffPitchTrack seed() {
        return StaffPitchTrack.fromVerifiedSamples(List.of(
                new float[] {600,160,20}, new float[] {900,160,20}, new float[] {1600,160,20}));
    }
    @Test public void followEitherBendWithoutChangingEstablishedPoints() {
        for (int sign : new int[]{1,-1}) {
            var old = seed();
            var corrected = old.extendOpening(rules(sign,5), rules(sign,5), W, H);
            assertTrue(corrected.verifiedAt(300));
            assertEquals(160 + sign*18, corrected.at(300)[0], 1.5);
            assertArrayEquals(old.at(750), corrected.at(750), 0);
        }
    }
    @Test public void requireCorroborationAndRealCurvature() {
        var old = seed();
        assertSame(old, old.extendOpening(rules(1,5),rules(0,5),W,H));
        assertSame(old, old.extendOpening(rules(1,5),rules(1,3),W,H));
        assertSame(old, old.extendOpening(rules(0,5),rules(0,5),W,H));
    }
    @Test public void flatBowlRequiresItsOwnUprightAndPaperBeyondTheInk() {
        byte[] a = rules(0, 0);
        for (int y = 71; y <= 107; y++) Arrays.fill(a, y*W+92, y*W+95, (byte) 0);
        for (int y = 96; y <= 104; y++) Arrays.fill(a, y*W+94, y*W+107, (byte) 0);
        assertTrue(HeaderHeadExclusions.flatSpineAndBowl(a, a, W, H, 20, 100, 100));
        byte[] b = a.clone();
        Arrays.fill(b, 70*W, 92*W, (byte) 255);
        assertFalse(HeaderHeadExclusions.flatSpineAndBowl(a, b, W, H, 20, 100, 100));
        for (int y = 90; y <= 110; y++) Arrays.fill(a, y*W+108, y*W+115, (byte) 0);
        assertFalse(HeaderHeadExclusions.flatSpineAndBowl(a, a, W, H, 20, 100, 100));
    }

    @Test public void requireSpaceBeyondThirdFlatOnBothPlanes() {
        byte[] a = rules(0, 5), b = a.clone();
        assertTrue(HeaderHeadExclusions.completeFlatRun(a, b, W, H, 150, 160, 20));
        for (int y = 67; y <= 103; y++) b[y*W+174] = 0;
        assertFalse(HeaderHeadExclusions.completeFlatRun(a, b, W, H, 150, 160, 20));
        assertFalse(HeaderHeadExclusions.completeFlatRun(b, a, W, H, 150, 160, 20));
        assertFalse(HeaderHeadExclusions.completeFlatRun(a, a, W, H, W-20, 160, 20));
    }
}
