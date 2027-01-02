// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import static org.junit.Assert.*;
import java.util.Arrays;
import java.util.List;
import org.junit.Test;

public final class HookPocketTest {
    private static final int W = 140, H = 100, X = 55, TIP = 20, Y = 48, G = 8;

    private static final class Page {
        final byte[] labels = new byte[W * H], ink = new byte[W * H];
        byte[] raw;

        Page() {
            Arrays.fill(ink, (byte) 255);
            for (int x = -4; x <= 4; x++)
                for (int y = -3; y <= 3; y++)
                    if (x * x / 17f + y * y / 10f <= 1)
                        put(X - 4 + x, Y + y, OmrMeasurePostProcessor.NOTEHEAD);
            for (int y = TIP; y <= Y; y++) put(X, y, OmrMeasurePostProcessor.STEM_OR_REST);
            for (int x = 1; x <= 7; x++) {
                put(X + x, TIP + x + 2, OmrMeasurePostProcessor.SYMBOL);
                put(X + x, TIP + x + 3, OmrMeasurePostProcessor.SYMBOL);
                put(X + x, TIP + x + 8, OmrMeasurePostProcessor.SYMBOL);
                put(X + x, TIP + x + 9, OmrMeasurePostProcessor.SYMBOL);
            }
            raw = ink.clone();
        }

        void put(int x, int y, byte label) {
            labels[y * W + x] = label;
            ink[y * W + x] = 0;
        }

        boolean owned() throws Exception {
            return owned(9.5f);
        }

        boolean owned(float offset) throws Exception {
            var pocket = IncomingTieGridScenes.make("Component", 54, X - 2, X + 8, TIP + 4, TIP + 15,
                    X + 3f, TIP + offset);
            var head = IncomingTieGridScenes.make("Component", 40, X - 8, X, Y - 3, Y + 3, X - 4f, (float) Y);
            var method = LedgerSpaceOwnership.class.getDeclaredMethod("recoveredHookPocket", byte[].class,
                    byte[].class, byte[].class, int.class, int.class, head.getClass(), List.class, float.class);
            method.setAccessible(true);
            return (boolean) method.invoke(null, labels, ink, raw, W, H, pocket, List.of(head), (float) G);
        }
    }

    @Test
    public void twoHooksCanEncloseAFalseOval() throws Exception {
        assertTrue(new Page().owned());
    }

    @Test
    public void preserveObservedHeadsAndRequireBothStrokesOnBothExposures() throws Exception {
        var missing = new Page();
        for (int dx = 1; dx <= 7; dx++)
            for (int d = 8; d <= 9; d++)
                missing.raw[(TIP + dx + d) * W + X + dx] = (byte) 255;
        assertFalse(missing.owned());
        var observed = new Page();
        for (int dx = 1; dx <= 6; dx++)
            observed.labels[(TIP + 7) * W + X + dx] = OmrMeasurePostProcessor.NOTEHEAD;
        assertFalse(observed.owned());
    }

    @Test public void onlyAThirdHookCanClaimTheMoreDistantPocket() throws Exception {
        var page = new Page();
        assertFalse(page.owned(14.5f));
        for (int x = 1; x <= 7; x++) {
            page.put(X + x, TIP + x + 15, OmrMeasurePostProcessor.SYMBOL);
            page.put(X + x, TIP + x + 16, OmrMeasurePostProcessor.SYMBOL);
        }
        assertFalse(page.owned(14.5f));
        page.raw = page.ink.clone();
        assertTrue(page.owned(14.5f));
        for (int x = 1; x <= 7; x++)
            page.labels[(TIP + x + 8) * W + X + x] = OmrMeasurePostProcessor.NOTEHEAD;
        assertFalse(page.owned(14.5f));
    }

    private static Page offsetTriple(int shift) {
        var page = new Page();
        for (int x = 1; x <= 7; x++) {
            for (int y = TIP; y <= Y; y++) {
                page.labels[y * W + X + x] = 0;
                page.ink[y * W + X + x] = (byte) 255;
            }
            for (int row : new int[] {1, 2, 7, 8, 15})
                page.put(X + x, TIP + x + row + shift, OmrMeasurePostProcessor.SYMBOL);
        }
        page.raw = page.ink.clone();
        return page;
    }

    @Test public void adjacentTipRowMustAgreeAcrossAllThreeReturns() throws Exception {
        var page = offsetTriple(-2);
        assertTrue(page.owned(14.5f));
        assertTrue(offsetTriple(2).owned(14.5f));
        page.raw = offsetTriple(2).ink;
        assertFalse(page.owned(14.5f));
        page.raw = page.ink.clone();
        for (int x = 1; x <= 7; x++) page.raw[(TIP + x + 13) * W + X + x] = (byte) 255;
        assertFalse(page.owned(14.5f));
    }

    @Test public void adjacentTipDoesNotEraseEvenWeakObservedHeadEvidence() throws Exception {
        var page = offsetTriple(-2);
        page.labels[(TIP + 9) * W + X + 3] = OmrMeasurePostProcessor.NOTEHEAD;
        assertFalse(page.owned(14.5f));
    }
}
