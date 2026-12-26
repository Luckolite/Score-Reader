// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import static org.junit.Assert.*;
import java.util.Arrays;
import java.util.List;
import org.junit.Test;

public final class FlagAndRuleTremoloTest {
    private static final int W = 160, H = 130, G = 10;
    private final byte[] ink = new byte[W * H], labels = new byte[W * H];
    private final List<PairedTremoloInk.Head> heads = List.of(head(0, 55), head(1, 85));

    public FlagAndRuleTremoloTest() { Arrays.fill(ink, (byte) 255); }

    private static PairedTremoloInk.Head head(int i, int x) {
        return new PairedTremoloInk.Head(i, 0, 0, x, 40, G, -1, List.of(), true,
                30, null, x - 5, 40, 75);
    }

    private boolean explained(PairedTremoloInk.Mark mark, byte[] raw, boolean unresolved) {
        var pair = new PairedTremoloInk.Pair(List.of(0), List.of(1), List.of(),
                List.of(mark), 2, unresolved);
        return PairedTremoloInk.explainedByPrint(pair, heads, ink, raw, labels, W, H);
    }

    @Test public void unbrokenRulesAreNotDetachedStrokes() {
        var mark = new PairedTremoloInk.Mark(58, 74, -.1, List.of(
                new PairedTremoloInk.Band(50, 1), new PairedTremoloInk.Band(60, 1)));
        for (int y : new int[] {50, 60}) for (int x = 15; x < W - 15; x++) {
            ink[y * W + x] = (byte) 130;
            labels[y * W + x] = OmrMeasurePostProcessor.STAFF;
        }
        assertTrue(explained(mark, ink.clone(), true));
        assertFalse(explained(mark, ink, true));
        assertFalse(explained(mark, ink.clone(), false));
        byte[] printed = ink.clone();
        for (int x = 58; x <= 74; x++) printed[50 * W + x] = 0;
        assertFalse(explained(mark, printed, true));
        for (int x = 35; x < 58; x++) ink[60 * W + x] = (byte) 255;
        assertFalse(explained(mark, ink.clone(), true));
    }


    @Test public void aSecondRuleSurvivesFlagsOnItsNearFlanks() {
        var mark = new PairedTremoloInk.Mark(58, 74, -.1, List.of(
                new PairedTremoloInk.Band(50, 1), new PairedTremoloInk.Band(60, 1)));
        for (int x = 20; x < W - 20; x++) {
            ink[50 * W + x] = ink[60 * W + x] = (byte) 145;
            labels[50 * W + x] = OmrMeasurePostProcessor.STAFF;
        }
        for (int y = 58; y <= 62; y++) {
            Arrays.fill(ink, y * W + 43, y * W + 58, (byte) 15);
            Arrays.fill(ink, y * W + 75, y * W + 89, (byte) 15);
        }
        assertTrue(explained(mark, ink.clone(), true));

        var darkBridge = ink.clone();
        Arrays.fill(darkBridge, 60 * W + 58, 60 * W + 75, (byte) 15);
        assertFalse(explained(mark, darkBridge, true));
        Arrays.fill(labels, (byte) 0);
        assertFalse(explained(mark, ink.clone(), true));
    }

    private void flag(int axis) {
        for (int y = 40; y <= 75; y++) ink[y * W + axis] = 0;
        for (int x = 1; x <= 9; x++)
            for (int y : new int[] {2, 3, 4, 10, 11, 12}) ink[(75 - x - y) * W + axis + x] = 0;
    }

    @Test public void twoFlagsNeedTheirOwnShaftsAndReturns() {
        var bands = List.of(new PairedTremoloInk.Band(59, 3), new PairedTremoloInk.Band(67, 3));
        var mark = new PairedTremoloInk.Mark(52, 58, -.7, bands);
        flag(50);
        assertFalse(explained(mark, ink.clone(), true));
        flag(80);
        assertTrue(explained(mark, ink.clone(), true));
        assertFalse(explained(new PairedTremoloInk.Mark(52, 76, -.7, bands), ink.clone(), true));
    }
}
