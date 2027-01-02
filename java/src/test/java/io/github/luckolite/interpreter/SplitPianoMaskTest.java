// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.Arrays;
import org.junit.Test;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class SplitPianoMaskTest {
    private static final int W = 180, H = 150;
    private final byte[] ink = new byte[W * H];
    private final byte[] labels = new byte[W * H];

    public SplitPianoMaskTest() {
        Arrays.fill(ink, (byte) 255);
    }

    private void fill(int left, int right, int top, int bottom, byte label) {
        for (int y = top; y <= bottom; y++) {
            Arrays.fill(ink, y * W + left, y * W + right + 1, (byte) 20);
            Arrays.fill(labels, y * W + left, y * W + right + 1, label);
        }
    }

    private boolean flat() {
        return FragmentedHeadRecovery.splitBassFlatInk(labels, ink, W, H, 90, 92, 20);
    }

    @Test public void keySpineAndSeparateBowlAreBothRequired() {
        fill(87, 89, 47, 91, OmrMeasurePostProcessor.CLEF_OR_KEY);
        assertFalse(flat());
        fill(96, 100, 76, 83, OmrMeasurePostProcessor.NOTEHEAD);
        assertTrue(flat());
        fill(87, 89, 47, 91, OmrMeasurePostProcessor.STEM_OR_REST);
        assertFalse(flat());
    }

    @Test public void descendingStemProtectsTheAttack() {
        fill(87, 89, 47, 91, OmrMeasurePostProcessor.CLEF_OR_KEY);
        fill(96, 100, 76, 83, OmrMeasurePostProcessor.NOTEHEAD);
        fill(90, 91, 91, 118, OmrMeasurePostProcessor.STEM_OR_REST);
        assertFalse(flat());
    }

    private boolean hook() {
        return FragmentedHeadRecovery.shortUpstemHookInk(ink, W, H, 90, 92, 20);
    }

    @Test public void shortThirdRailRequiresBothLongerRails() {
        fill(85, 97, 87, 97, (byte) 0);
        fill(50, 98, 68, 78, (byte) 0);
        assertFalse(hook());
        fill(50, 98, 49, 59, (byte) 0);
        assertTrue(hook());
        fill(50, 85, 87, 97, (byte) 0);
        assertFalse(hook());
    }

    @Test public void solidBodyDoesNotProveAThirdHook() {
        fill(85, 97, 87, 97, (byte) 0);
        fill(50, 98, 49, 78, (byte) 0);
        assertFalse(hook());
    }
}
