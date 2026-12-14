// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.Arrays;
import org.junit.Test;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public final class DetachedBowAboveTipTest {
    private static final int W = 200, H = 180, X = 90, TIP = 60;
    private final byte[] gray = new byte[W * H];

    private void draw(boolean curved) {
        Arrays.fill(gray, (byte) 240);
        for (int y = TIP; y < TIP + 60; y++) gray[y * W + X] = 30;
        for (int x = -64; x <= 64; x++) {
            int y = TIP - 10 + (curved ? Math.round(.002f * x * x - .12f * x) : 0);
            for (int dy = -2; dy <= 2; dy++) gray[(y + dy) * W + X + x] = 35;
        }
    }

    private boolean matches() {
        return OmrScoreInterpreter.detachedBowAboveTip(gray, W, H, new int[]{X, TIP, -1}, 20);
    }

    @Test public void bareStemBelowShallowBow() {
        draw(true);
        assertTrue(matches());
    }

    @Test public void connectedTipIsNotDetached() {
        draw(true);
        for (int y = TIP - 10; y < TIP; y++) gray[y * W + X] = 30;
        assertFalse(matches());
    }

    @Test public void preservesFlagBeneathArc() {
        draw(true);
        for (int y = TIP + 6; y < TIP + 15; y++)
            Arrays.fill(gray, y * W + X, y * W + X + 12, (byte) 35);
        assertFalse(matches());
    }

    @Test public void straightRailIsNotAnArc() {
        draw(false);
        assertFalse(matches());
    }
}
