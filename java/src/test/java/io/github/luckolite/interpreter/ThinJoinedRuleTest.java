// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.util.Arrays;
import org.junit.Test;

public class ThinJoinedRuleTest {
    private static final int W = 121, H = 109, X = 60;
    private static final int TOP = 12, UPPER = 36, LOWER = 72, BOTTOM = 96;
    private final byte[] raw = new byte[W * H];
    private final byte[] labels = new byte[W * H];
    private final byte[] gray;

    public ThinJoinedRuleTest() {
        Arrays.fill(raw, (byte) 255);
        for (int base : new int[] {TOP, LOWER}) {
            for (int y = base; y <= base + 24; y += 6) {
                Arrays.fill(raw, y * W, (y + 1) * W, (byte) 170);
            }
        }
        for (int y = TOP; y <= BOTTOM; y++) {
            raw[y * W + X] = 100;
            labels[y * W + X] = OmrMeasurePostProcessor.STEM_OR_REST;
        }
        gray = raw.clone();
    }

    private boolean supported() {
        return OmrMeasurePostProcessor.compactBarAxis(labels, gray, raw, W, X, TOP, UPPER, LOWER, BOTTOM);
    }

    @Test public void oneColumnWithAntialiasedStaffEdge() {
        raw[BOTTOM * W + X] = (byte) 195;
        labels[TOP * W + X] = 0;
        assertTrue(supported());
    }

    @Test public void excludesIndependentStemsAndSourceOnlyJoins() {
        int at = 54 * W + X;
        gray[at] = (byte) 255;
        assertFalse(supported());
        gray[at] = 100;
        raw[at] = (byte) 255;
        assertFalse(supported());
        raw[at] = 100;
        labels[at] = 0;
        assertFalse(supported());
    }

    @Test public void excludesOverrunAndWideShadows() {
        raw[(TOP - 3) * W + X] = 100;
        assertFalse(supported());
        raw[(TOP - 3) * W + X] = (byte) 255;
        for (int y = UPPER; y <= LOWER; y++)
            Arrays.fill(raw, y * W + X - 2, y * W + X + 3, (byte) 125);
        assertFalse(supported());
    }

    @Test public void rejectsRuleOnlyAcrossGutter() {
        for (int y = LOWER + 1; y < BOTTOM; y++) {
            raw[y * W + X] = (byte) 255;
            gray[y * W + X] = (byte) 255;
        }
        assertFalse(supported());
    }

    private boolean clear() {
        return OmrMeasurePostProcessor.clearJoinedAxis(labels,gray,raw,W,X,TOP,UPPER,LOWER,BOTTOM);
    }

    @Test public void miniatureRuleCannotBypassNearbyHeadOwnership() {
        assertTrue(clear());
        labels[(TOP + 2) * W + X - 2] = OmrMeasurePostProcessor.NOTEHEAD;
        assertTrue(supported());
        assertFalse(clear());
    }

    @Test public void eitherRasterCanRevealAnUnlabelledShoulder() {
        for (byte[] plane : new byte[][]{raw, gray}) {
            int at = (TOP + 9) * W + X;
            Arrays.fill(plane, at - 3, at + 4, (byte) 40);
            assertTrue(supported());
            assertFalse(clear());
            Arrays.fill(plane, at - 3, at + 4, (byte) 255);
            plane[at] = 100;
        }
        assertTrue(clear());
    }
}
