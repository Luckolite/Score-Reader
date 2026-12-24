// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.Arrays;
import org.junit.Test;
import static org.junit.Assert.*;

public class InnerLedgerBeamTest {
    private static final int W = 240, H = 210;
    private static void rect(byte[] data, int left, int top, int width, int height, int value) {
        for (int y = top; y < top + height; y++)
            Arrays.fill(data, W*y + left, W*y + left + width, (byte) value);
    }

    @Test public void requireTheFilledHeadLedgerStemAndBeam() {
        var gray = new byte[W * H];
        Arrays.fill(gray, (byte) 255);
        var labels = new byte[gray.length];
        rect(labels, 108, 90, 25, 21, OmrMeasurePostProcessor.NOTEHEAD);
        rect(gray, 108, 90, 25, 21, 0);
        rect(gray, 100, 115, 41, 4, 0);
        rect(gray, 131, 40, 3, 61, 0);
        assertFalse(InnerLedgerBeam.proved(gray, labels, W, H, 120, 100, 146, 20));
        rect(gray, 76, 40, 109, 10, 0);
        assertTrue(InnerLedgerBeam.proved(gray, labels, W, H, 120, 100, 146, 20));
        rect(gray, 100, 115, 41, 4, 255);
        assertFalse(InnerLedgerBeam.proved(gray, labels, W, H, 120, 100, 146, 20));
        rect(gray, 100, 100, 41, 4, 0);
        assertFalse(InnerLedgerBeam.proved(gray, labels, W, H, 120, 100, 146, 20));
    }

    @Test public void roundTheShaftSearchBeforeCheckingThePageEdge() {
        byte[] gray = new byte[W * H], labels = new byte[W * H];
        Arrays.fill(gray, (byte) 255);
        rect(labels, 114, 36, 13, 13, OmrMeasurePostProcessor.NOTEHEAD);
        rect(gray, 114, 36, 13, 13, 0);
        rect(gray, 108, 50, 25, 3, 0);
        rect(gray, 126, 0, 2, 43, 0);
        assertFalse(InnerLedgerBeam.proved(gray, labels, W, H, 120, 42, 67, 10.5f));
    }
}
