// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.Arrays;
import java.util.List;
import org.junit.Test;
import static org.junit.Assert.*;

public class OppositeStemSlurTest {
    private static final int W = 320, H = 250;
    private static ScoreNoteEvent head(int staff, float x, int step, int stem, int beams) {
        return new ScoreNoteEvent(0, x, step, staff, 2, (120 + staff * 60 - step * 8f) / H,
                false, 0, beams, 2, beams == 0 ? 1 : 0).withStemDirection(stem);
    }

    private static ScorePageInterpretation opening(boolean aligned) {
        return new ScorePageInterpretation(List.of(new MeasureRegion(0, .16f, 0, 1),
                new MeasureRegion(.17f, .57f, 0, 1), new MeasureRegion(.58f, 1, 0, 1)), List.of(head(0, .5f, 0, 1, 1),
                head(0, .5f, -4, -1, 1), head(0, .8f, -2, -1, 1),
                head(1, aligned ? .5f : .7f, -2, -1, 0)));
    }

    @Test public void continuousThinStrokeWithAnOpposedEighthPair() {
        byte[] gray = new byte[W * H];
        Arrays.fill(gray, (byte) 255);
        for (int y = 70; y <= 120; y++) gray[y * W + 35] = 0;
        for (int dx = 0; dx < 65; dx++) for (int d = -1; d <= 1; d++)
            gray[(86 - Math.round(.27f * dx) + d) * W + 35 + dx] = 0;
        var fixed = OppositeStemSlur.apply(opening(true), gray, W, H);
        assertEquals(0, fixed.notes().get(0).beamCount());
        assertTrue(fixed.openingPickup());
        assertEquals(1, ScoreOpeningDuration.provedQuarterBeats(fixed, 6), 0);
        assertEquals(1, fixed.notes().get(1).beamCount());
        var shifted = opening(false);
        assertSame(shifted, OppositeStemSlur.apply(shifted, gray, W, H));
    }

    @Test public void shortFlagOrThickBeamIsNotASlur() {
        for (int length : new int[]{18, 65}) {
            byte[] gray = new byte[W * H];
            Arrays.fill(gray, (byte) 255);
            for (int y = 70; y <= 120; y++) gray[y * W + 35] = 0;
            int radius = length == 18 ? 1 : 5;
            for (int dx = 0; dx < length; dx++) for (int d = -radius; d <= radius; d++)
                gray[(86 - Math.round(.27f * dx) + d) * W + 35 + dx] = 0;
            var original = opening(true);
            assertSame(original, OppositeStemSlur.apply(original, gray, W, H));
        }
    }
}
