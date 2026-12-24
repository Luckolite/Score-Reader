// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import static org.junit.Assert.*;
import org.junit.Test;
import java.util.Arrays;

public class PairedFlatHeaderTest {
    private static final int W = 360, H = 380, GAP = 20, UPPER = 60, LOWER = 220;
    private final byte[] labels = new byte[W*H];
    private final byte[] gray = new byte[W*H];

    public PairedFlatHeaderTest() {
        Arrays.fill(gray, (byte)255);
        for (int top : new int[] {UPPER, LOWER})
            for (int y = top; y <= top + 4 * GAP; y += GAP)
                Arrays.fill(gray, y * W, (y+1) * W, (byte)0);
    }

    private void flat(int x, int y) {
        for (int v = -32; v <= 14; v++) for (int u = 0; u <= 14; u++) {
            if (u >= 3 && (v < -7 || v > 11 || u < 10 && v >= -4 && v <= 6)) continue;
            int i = (y+v) * W + x+u;
            labels[i] = OmrMeasurePostProcessor.CLEF_OR_KEY;
            gray[i] = 0;
        }
    }

    private void draw(int n, int shift) {
        int[] steps = {0,-3,1,-2,2,-1,3};
        for (int i = 0; i < n; i++) {
            flat(110 + i*20, UPPER + 40 + steps[i]*10);
            flat(110 + i*20 + shift, LOWER + 60 + steps[i]*10);
        }
    }

    private int count() {
        return PairedFlatHeader.count(labels, gray, W, H, 205, UPPER + 9, GAP, LOWER, GAP);
    }

    @Test public void complementaryRulesResolveTheLocalStaffOffset() {
        draw(3, 2);
        assertEquals(3, count());
    }

    @Test public void bothStavesConfirmSignatureCrossingEstimatedStart() {
        draw(6, 3);
        assertEquals(6, count());
    }

    @Test public void interruptedRowCannotReduceTheCount() {
        draw(4, 2);
        flat(190, UPPER + 60);
        assertEquals(0, count());
    }

    @Test public void unrelatedSpinesDoNotEstablishAnOpening() {
        draw(4, 13);
        assertEquals(0, count());
    }

    @Test public void requireMatchingAccidentalEvidence() {
        draw(5, 0);
        Arrays.fill(labels, (byte)0);
        assertEquals(0, count());
    }

    @Test public void aDamagedSuffixDoesNotMakeAShorterSignature() {
        draw(3, 0);
        for (int y : new int[] {UPPER, LOWER})
            for (int v = y; v < y + 45; v++) {
                gray[v*W+170] = 0;
                labels[v*W+170] = OmrMeasurePostProcessor.CLEF_OR_KEY;
            }
        assertEquals(0, count());
    }

    @Test public void ledgerAccidentalMustBelongToLeadingChord() {
        assertTrue(PairedFlatHeader.ledgerOwner(120, 20, 140, 75, 84, 86, 143));
        assertFalse(PairedFlatHeader.ledgerOwner(120, 20, 130, 75, 84, 86, 130));
        assertFalse(PairedFlatHeader.ledgerOwner(120, 20, 140, 75, 84, 104, 143));
        assertFalse(PairedFlatHeader.ledgerOwner(120, 20, 140, 75, 84, 86, 120));
        assertFalse(PairedFlatHeader.ledgerOwner(120, 20, 140, 87, 84, 86, 143));
    }
}
