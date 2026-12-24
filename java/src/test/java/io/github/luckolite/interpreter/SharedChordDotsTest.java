// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.Arrays;
import java.util.List;
import org.junit.Test;
import static org.junit.Assert.*;

public class SharedChordDotsTest {
    private static final int W = 400, H = 240;

    private static ScorePageInterpretation chord(boolean open, int upperStem) {
        var lower = new ScoreNoteEvent(0, .1f, 0, 0, 2, 110f / H, false,
                open ? 0 : 1, open ? 0 : 1, 0, open ? 2 : 0).withStemDirection(open ? 1 : 0);
        var upper = new ScoreNoteEvent(0, .1f, 5, 0, 2, 60f / H, false, 1, 0, 0,
                open ? 2 : 1).withStemDirection(upperStem);
        return new ScorePageInterpretation(List.of(new MeasureRegion(0, 1, .1f, .94f)), List.of(lower, upper));
    }

    private static byte[] paper(boolean shaft, boolean lowerDot) {
        byte[] gray = new byte[W * H];
        Arrays.fill(gray, (byte) 255);
        if (shaft) for (int y = 28; y <= 110; y++) gray[y * W + 52] = 0;
        for (int dy = -3; dy <= 3; dy++) for (int dx = -3; dx <= 3; dx++) {
            if (dx * dx + dy * dy > 10) continue;
            gray[(60 + dy) * W + 70 + dx] = 0;
            if (lowerDot) gray[(100 + dy) * W + 70 + dx] = 0;
        }
        return gray;
    }

    private static ScorePageInterpretation apply(ScorePageInterpretation page, byte[] raw) {
        return DottedOpenChordInk.apply(page, null, paper(true, true), raw, W, H,
                List.of(new PlayingTechniqueDetector.Staff(30, 110, 20, 0, 2)));
    }

    @Test public void lowerHeadAdoptsTheSharedUpstem() {
        var n = apply(chord(false, 1), paper(true, true)).notes().get(0);
        assertEquals(1, n.stemDirection());
        assertEquals(0, n.beamCount());
        assertEquals(1, n.augmentationDots());
        assertEquals(1, n.unbeamedDurationBeats(), 0);
    }

    @Test public void absentShaftOrOpposingDirectionPreservesFlag() {
        var same = chord(false, 1);
        var opposite = chord(false, -1);
        assertSame(same, apply(same, paper(false, true)));
        assertSame(opposite, apply(opposite, paper(true, true)));
    }

    @Test public void openHeadsNeedSeparateDotsInBothRasters() {
        var input = chord(true, 1);
        assertSame(input, apply(input, paper(true, false)));
        assertSame(input, apply(input, paper(false, true)));
        assertEquals(1, apply(input, paper(true, true)).notes().get(0).augmentationDots());
        var opposite = chord(true, -1);
        assertSame(opposite, apply(opposite, paper(true, true)));
    }
}
