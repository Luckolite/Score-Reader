// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.Arrays;
import java.util.List;
import org.junit.Test;
import static org.junit.Assert.*;

public class EnsembleRailEndTest {
    private static final int W = 320, H = 256;

    private static ScoreNoteEvent event(int x, int step, int beam, int direction) {
        return new ScoreNoteEvent(0, x / (float) W, step, 0, 3, (144f - 8 * step) / H, false, 0, beam,
                ScoreNoteEvent.ACCIDENTAL_FROM_KEY, 0).withStemDirection(direction);
    }

    private static byte[] rail(int length) {
        byte[] ink = new byte[W * H];
        Arrays.fill(ink, (byte) 255);
        for (int j = 70; j <= 90; j++)
            Arrays.fill(ink, j * W + 168 - length, j * W + 169, (byte) 0);
        return ink;
    }

    private static int remaining(int length, int stem) {
        var notes = List.of(event(120, 3, 2, 1), event(160, 0, 1, 1), event(160, 8, 2, stem));
        return SixteenthBeamRailAlias.remove(notes, List.of(new MeasureRegion(0, 1, 0, 1)),
                rail(40), rail(length), W, H).size();
    }

    @Test public void longDoubleRailMustAppearInBothImages() {
        assertEquals(2, remaining(40, 0));
        assertEquals(3, remaining(17, 0));
        assertEquals(3, remaining(40, -1));
    }
}
