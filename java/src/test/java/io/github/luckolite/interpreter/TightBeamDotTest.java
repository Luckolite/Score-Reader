// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.Arrays;
import java.util.List;
import org.junit.Test;
import static org.junit.Assert.*;

public final class TightBeamDotTest {
    private static final int W = 140, H = 160;

    @Test public void aCenteredUpperArticulationBelongsToTheFollowingDownstem() throws Exception {
        assertTrue(owned(72, 46, true, false));
        assertFalse(owned(64, 46, true, false));
        assertFalse(owned(72, 46, false, false));
    }

    @Test public void aBrokenLedgerCapMustRemainJoinedInBothRasters() throws Exception {
        assertTrue(owned(60, 46, true, true));
        assertFalse(owned(60, 46, true, false));
    }

    private static boolean owned(int x, int y, boolean beams, boolean joined) throws Exception {
        var c = Class.forName(OmrScoreInterpreter.class.getName() + "$Component");
        var constructor = c.getDeclaredConstructors()[0];
        constructor.setAccessible(true);
        var head = constructor.newInstance(140, 41, 55, 46, 58, 48f, 52f);
        int cy = x == 60 ? 46 : 58;
        var next = constructor.newInstance(140, 65, 79, cy - 6, cy + 6, 72f, (float) cy);
        var dot = constructor.newInstance(6, x - 1, x, y - 1, y + 1, (float) x, (float) y);
        var owner = AugmentationDotCount.class.getDeclaredMethod("followingTripleBeamMark",
                byte[].class, byte[].class, int.class, int.class, c, c, List.class, float.class);
        owner.setAccessible(true);
        byte[] paper = new byte[W * H];
        Arrays.fill(paper, (byte) 255);
        for (int i = 0; i < 2; i++) {
            int center = 48 + i * 24, row = i == 0 ? 52 : cy;
            for (int j = row - 5; j <= row + 5; j++)
                Arrays.fill(paper, j * W + center - 7, j * W + center + 8, (byte) 0);
            for (int j = row; j <= 106; j++) paper[j * W + center - 7] = 0;
        }
        if (beams) for (int band : new int[]{83, 92, 101})
            for (int row = band; row <= band + 5; row++)
                Arrays.fill(paper, row * W + 41, row * W + 66, (byte) 0);
        for (int row = y - 1; row <= y + 1; row++)
            Arrays.fill(paper, row * W + x - 1, row * W + x + 1, (byte) 0);
        byte[] raw = paper.clone();
        if (x == 60) for (int row = y - 1; row <= y + 1; row++) {
            Arrays.fill(paper, row * W + x + 1, row * W + 66, (byte) 120);
            if (joined) Arrays.fill(raw, row * W + x + 1, row * W + 66, (byte) 120);
        }
        return (Boolean) owner.invoke(null, paper, raw, W, H, head, dot, List.of(head, next), 12f);
    }

    @Test public void onlyAnEmptyPocketBetweenTwoAnchoredShaftsIsRejected() {
        byte[] labels = new byte[W * H], ink = new byte[W * H];
        Arrays.fill(ink, (byte) 255);
        var oval = new SymbolStemHeadRecovery.Head(62, 54, 78, 66, 80, 70, 60);
        for (int col : new int[]{62, 78}) {
            for (int y = 54; y < 90; y++) {
                ink[y * W + col] = 0;
                labels[y * W + col] = OmrMeasurePostProcessor.STEM_OR_REST;
            }
            for (int y = 87; y < 95; y++) {
                Arrays.fill(ink, y * W + col - 10, y * W + col, (byte) 0);
                Arrays.fill(labels, y * W + col - 10, y * W + col, OmrMeasurePostProcessor.NOTEHEAD);
            }
        }
        assertFalse(SymbolStemHeadRecovery.beamPocket(labels, ink, W, H, oval, 12));
        for (int y = 51; y <= 55; y++) {
            Arrays.fill(ink, y * W + 62, y * W + 79, (byte) 0);
            Arrays.fill(labels, y * W + 62, y * W + 79, OmrMeasurePostProcessor.SYMBOL);
        }
        assertTrue(SymbolStemHeadRecovery.beamPocket(labels, ink, W, H, oval, 12));
        labels[61 * W + 70] = OmrMeasurePostProcessor.NOTEHEAD;
        assertFalse(SymbolStemHeadRecovery.beamPocket(labels, ink, W, H, oval, 12));
        labels[61 * W + 70] = 0;
        Arrays.fill(labels, 87 * W + 68, 95 * W, (byte) 0);
        assertFalse(SymbolStemHeadRecovery.beamPocket(labels, ink, W, H, oval, 12));
    }
}
