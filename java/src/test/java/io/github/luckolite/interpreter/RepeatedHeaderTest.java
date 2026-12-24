// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import static org.junit.Assert.assertEquals;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import org.junit.Test;

public class RepeatedHeaderTest {
    private static final int W = 640, H = 400, GAP = 16;

    private static byte[] raster(boolean last) {
        byte[] pixels = new byte[W * H];
        Arrays.fill(pixels, (byte) 255);
        for (int i = 0; i < 3; i++) {
            int center = 80 + 120 * i;
            for (int rule = -2; rule <= 2; rule++)
                Arrays.fill(pixels, (center + rule * GAP) * W + 8, (center + rule * GAP) * W + W - 8, (byte) 0);
            if (!last && i == 2) continue;
            for (int y = -14; y <= 14; y++) {
                int offset = (center + y) * W + 64;
                Arrays.fill(pixels, offset + 1, offset + 7, (byte) 0);
                if (y <= 6) Arrays.fill(pixels, offset - 8 - y / 3, offset - 3 - y / 3, (byte) 0);
                if (y == 6 || y == 7) Arrays.fill(pixels, offset - 12, offset + 11, (byte) 0);
            }
        }
        return pixels;
    }

    private static int remaining(boolean last, boolean stem, boolean aligned) {
        var notes = new ArrayList<ScoreNoteEvent>();
        notes.add(new ScoreNoteEvent(0, .05f, 4, 2, 3, .8f, false, 0, 0,
                ScoreNoteEvent.ACCIDENTAL_FROM_KEY, 1).withStemDirection(stem ? 1 : 0));
        for (int i = 1; i <= 3; i++) for (int hand = 1; hand <= 2; hand++)
            notes.add(new ScoreNoteEvent(0, .25f * i + (aligned || hand == 1 ? 0 : .05f), 2, hand, 3,
                    hand == 1 ? .54f : .84f, false, 0, 0, ScoreNoteEvent.ACCIDENTAL_FROM_KEY, 1)
                    .withStemDirection(1));
        var capture = CenteredWholeMeasureRest.reconcilePitchAliases(notes, List.of(), List.of(new MeasureRegion(.05f, 1, 0, 1)),
                List.of(), raster(true), raster(last), W, H);
        return capture.notes().size();
    }

    @Test public void isolatedDigitRequiresRepeatedInkAndSharedAttacks() {
        assertEquals(6, remaining(true, false, true));
        assertEquals(7, remaining(false, false, true));
        assertEquals(7, remaining(true, true, true));
        assertEquals(7, remaining(true, false, false));
    }
}
