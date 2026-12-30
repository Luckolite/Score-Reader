// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.Arrays;
import org.junit.Test;

import static org.junit.Assert.*;

public final class BareRuledTipTest {
    private static final int W = 200;
    private final byte[] ink = new byte[W * W];

    private void rect(int x, int y, int width, int height) {
        for (int i = y; i < y + height; i++) Arrays.fill(ink, i * W + x, i * W + x + width, (byte) 20);
    }

    private void staff() {
        Arrays.fill(ink, (byte) 250);
        for (int y = 48; y <= 112; y += 16) rect(20, y, 160, 3);
        rect(99, 55, 3, 60);
    }

    private boolean bare() {
        return OmrScoreInterpreter.bareRuledTip(ink, W, W, 100, 114, 46, 16);
    }

    @Test public void threeThinRulesWithAnUnevenEdge() {
        staff();
        rect(78, 111, 20, 1);
        assertTrue(bare());
    }

    @Test public void hookedFlagCrossingAllThreeRules() {
        staff();
        rect(100, 108, 7, 5);
        rect(105, 102, 7, 7);
        rect(110, 83, 3, 22);
        assertFalse(bare());
    }

    @Test public void oneSidedBeamSharesTheBottomRule() {
        staff();
        rect(99, 107, 67, 8);
        assertFalse(bare());
    }

    @Test public void thinnerBeamAddsOneRowToBothEdgesOfTheRule() {
        staff();
        rect(99, 111, 67, 5);
        assertFalse(bare());
    }

    @Test public void continuingBeamSharesTheBottomRule() {
        staff();
        rect(36, 107, 130, 8);
        assertFalse(bare());
    }

    @Test public void noProofAcrossAMissingRule() {
        staff();
        Arrays.fill(ink, 80 * W, 83 * W, (byte) 255);
        assertFalse(bare());
    }
}
