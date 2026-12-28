// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.List;
import org.junit.Test;
import static org.junit.Assert.*;

public final class PairedOpeningCutGlyphTest {
    @Test public void unlabeledCutRequiresAlignedCopiesBeforeBothAttacks() {
        assertEquals(List.of(new ScoreMeterChange(0, 2, 2)), candidates(true, true, 0));
        assertFalse(candidates(true, false, 0).contains(new ScoreMeterChange(0, 2, 2)));
        assertFalse(candidates(true, true, 18).contains(new ScoreMeterChange(0, 2, 2)));
    }

    private static List<ScoreMeterChange> candidates(boolean upperCut, boolean lowerCut, int shift) {
        var upper = new HeaderSymbolNormalizationTest.Page(upperCut, false);
        var lower = new HeaderSymbolNormalizationTest.Page(lowerCut, false);
        int width = upper.w, height = 336, displacement = 104;
        byte[] ink = new byte[width * height];
        java.util.Arrays.fill(ink, (byte) 255);
        System.arraycopy(upper.gray, 0, ink, 0, upper.gray.length);
        for (int y = 70; y < 155; y++)
            for (int x = 0; x < width; x++) {
                int target = x >= 105 && x <= 147 ? x + shift : x;
                ink[(y + displacement) * width + target] = lower.gray[y * width + x];
            }
        byte[] labels = new byte[ink.length];
        var measure = new MeasureRegion(112f / width, .95f, 70f / height, 258f / height);
        var notes = List.of(
                new ScoreNoteEvent(0, .2f, 4, 0, 2, 111f / height, false, 0, 0, 0, 1),
                new ScoreNoteEvent(0, .2f, 4, 1, 2, 215f / height, false, 0, 0, 0, 1));
        return MeterChangeDetector.rasterCandidates(labels, ink, width, height,
                List.of(measure), notes, false, null, null);
    }
}
