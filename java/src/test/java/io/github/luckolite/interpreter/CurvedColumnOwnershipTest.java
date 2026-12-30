// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.Arrays;
import org.junit.Test;
import static org.junit.Assert.*;

public class CurvedColumnOwnershipTest {
    private static final int W = 80, H = 90;
    private final byte[] labels = new byte[W * H], raw = new byte[W * H], gray = new byte[W * H];

    private void ink(int x, int y, int type) {
        int at = y * W + x;
        labels[at] = (byte) type;
        gray[at] = 24;
        raw[at] = 40;
    }

    private boolean pocket() {
        return OmrScoreInterpreter.singleReturnPocket(labels, gray, raw, W, H, 36, 30, 10);
    }

    @Test public void dimReturnNeedsAnOwnedContinuousShaft() {
        Arrays.fill(gray, (byte) 235);
        Arrays.fill(raw, (byte) 134);
        for (int y = 19; y < 60; y++) ink(33, y, 1);
        for (int y = 26; y < 43; y++) ink(y < 31 ? 40 : 42, y, 5);
        assertFalse(pocket());
        for (int y = 48; y < 61; y++)
            for (int x = 20; x < 32; x++) ink(x, y, 2);
        assertTrue(pocket());
        for (int y = 39; y < 46; y++) raw[y * W + 33] = (byte) 235;
        assertFalse(pocket());
        for (int y = 39; y < 46; y++) raw[y * W + 33] = 40;
        for (int y = 26; y < 43; y++) raw[y * W + 37] = 50;
        assertFalse(pocket());
    }

    @Test public void compressedOwnerCanRequestProofWithoutAuthorizingATransfer() {
        assertTrue(OmrScoreInterpreter.displacedColumnFrame(10, 12, 8, true));
        assertFalse(OmrScoreInterpreter.displacedColumnFrame(10, 12, 8, false));
        assertFalse(OmrScoreInterpreter.displacedColumnFrame(10, 12, 11, true));
        assertFalse(OmrScoreInterpreter.displacedColumnFrame(7, 12, 8, true));
        assertTrue(OmrScoreInterpreter.displacedColumnFrame(12, 12, 11, false));
    }
}
