// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import java.util.Arrays;
import java.util.List;
import org.junit.Test;

/** Original synthetic chord with a short first ledger and two touching space notes. */
public class LedgerSpacePairTest {
    private static final int W = 160, H = 160, X = 80, Y = 40, GAP = 20;
    private final byte[] gray = new byte[W * H];
    private final byte[] labels = new byte[W * H];
    private final byte[] raw;

    public LedgerSpacePairTest() {
        Arrays.fill(gray, (byte) 250);
        for (int center : new int[] {Y, Y + 30, Y + 50}) {
            byte label = center == Y ? OmrMeasurePostProcessor.NOTEHEAD : OmrMeasurePostProcessor.SYMBOL;
            for (int v = -10; v <= 10; v++) {
                for (int u = -12; u <= 12; u++) {
                    if (u * u / 144.0 + v * v / 100.0 > 1) continue;
                    double slant = u - v * .26;
                    int at = (center + v) * W + X + u;
                    if (slant * slant / 16 + v * v / 64.0 > 1) gray[at] = 20;
                    labels[at] = label;
                }
            }
        }
        for (int y = Y - 1; y <= Y + 1; y++)
            Arrays.fill(gray, y * W + X - 22, y * W + X + 23, (byte) 30);
        for (int y = Y + GAP; y < H; y += GAP)
            Arrays.fill(gray, y * W, (y + 1) * W, (byte) 30);
        raw = gray.clone();
    }

    private List<SeededWholeHeadRecovery.Head> recover() {
        return SeededWholeHeadRecovery.ledgerSpacePair(labels, gray, raw, W, H, GAP, Y + GAP, X, Y);
    }

    @Test public void bothOpeningsSurviveGrayPaperInRawScan() {
        for (int i = (Y + GAP) * W; i < raw.length; i++)
            if ((raw[i] & 255) > 200) raw[i] = (byte) 190;
        var heads = recover();
        assertEquals(2, heads.size());
        assertEquals(Y + 30, heads.get(0).y(), .1f);
        assertEquals(Y + 50, heads.get(1).y(), .1f);
    }

    @Test public void existingLabelsCannotDuplicateTheChord() {
        Arrays.fill(labels, (Y + 22) * W, (Y + 39) * W, OmrMeasurePostProcessor.NOTEHEAD);
        assertTrue(recover().isEmpty());
    }

    @Test public void symbolEightWithoutLedgerHeadIsInsufficient() {
        Arrays.fill(gray, (Y - 12) * W, (Y + 12) * W, (byte) 245);
        assertTrue(recover().isEmpty());
    }

    @Test public void fillingOneBowlInEitherImageBlocksBothNotes() {
        Arrays.fill(raw, (Y + 42) * W, (Y + 59) * W, (byte) 20);
        assertTrue(recover().isEmpty());
        System.arraycopy(gray, 0, raw, 0, gray.length);
        Arrays.fill(gray, (Y + 42) * W, (Y + 59) * W, (byte) 20);
        assertTrue(recover().isEmpty());
    }
}
