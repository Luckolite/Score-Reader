// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.BitSet;
import java.util.List;
import org.junit.Test;
import static org.junit.Assert.*;

public class PairedCounterSignsTest {
    private static final int W = 300, H = 240;

    private static ScoreNoteEvent held(int hand, int sign) {
        return new ScoreNoteEvent(0, .5f, 6 - 2 * hand, hand, 2, .25f + .5f * hand,
                false, 0, 0, sign, 2, 1, 0, 0, hand == 0 ? 30 : 18).withStemDirection(-1);
    }

    private static void sign(byte[] mask, byte[] ink, int y) {
        for (int row = -26; row <= 26; row++) {
            int p = (y + row) * W + 122;
            Arrays.fill(mask, p - 6, p + 7, OmrMeasurePostProcessor.CLEF_OR_KEY);
            if (row < 8) Arrays.fill(ink, p - 6, p - 3, (byte) 0);
            if (row > -8) Arrays.fill(ink, p + 4, p + 7, (byte) 0);
            if (Math.abs(Math.abs(row) - 8) <= 3) Arrays.fill(ink, p - 9, p + 10, (byte) 0);
        }
    }

    @Test public void recoveredAndOriginalOwnersNeedMatchingInk() throws Exception {
        var method = PairedPrintedTriplets.ParallelOctavePulses.class.getDeclaredMethod("counterSigns",
                List.class, int.class, int.class, List.class, int.class, BitSet.class, MeasureRegion.class,
                byte[].class, byte[].class, int.class, int.class, float.class);
        method.setAccessible(true);
        var mask = new byte[W * H];
        var ink = new byte[W * H];
        Arrays.fill(ink, (byte) 255);
        var bar = new MeasureRegion(0, 1, 0, 1);
        int key = ScoreNoteEvent.ACCIDENTAL_FROM_KEY;
        var old = new ArrayList<>(List.of(held(1, key)));
        var added = new ArrayList<>(List.of(held(0, key)));
        sign(mask, ink, H / 4);
        method.invoke(null, old, 0, 1, added, 0, new BitSet(), bar, mask, ink, W, H, 20f);
        assertEquals(key, added.get(0).writtenAccidental());
        sign(mask, ink, H * 3 / 4);
        method.invoke(null, old, 0, 1, added, 0, new BitSet(), bar, mask, ink, W, H, 20f);
        assertEquals(0, added.get(0).writtenAccidental());
        assertEquals(0, old.get(0).writtenAccidental());
    }
}
