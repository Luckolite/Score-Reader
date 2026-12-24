// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertSame;

import java.util.Arrays;
import java.util.List;
import org.junit.Test;

public class HeldQuarterInkTest {
    private static final int W = 400, H = 240;
    private static final List<PlayingTechniqueDetector.Staff> STAFFS = List.of(
            new PlayingTechniqueDetector.Staff(25, 94, 17.25f, 0, 2),
            new PlayingTechniqueDetector.Staff(150, 219, 17.25f, 1, 2));

    private static ScoreNoteEvent note(float x, int flags) {
        return new ScoreNoteEvent(0, x, 3, 0, 2, .28f, false, 0, flags,
                ScoreNoteEvent.ACCIDENTAL_FROM_KEY, 0).withStemDirection(1);
    }

    private static ScorePageInterpretation page(int lastFlags) {
        var held = new ScoreNoteEvent(0, .15f, 7, 1, 2, .66f, false, 0, 0,
                ScoreNoteEvent.ACCIDENTAL_FROM_KEY, 1).withStemDirection(-1);
        return new ScorePageInterpretation(List.of(new MeasureRegion(0, 1, 0, 1)),
                List.of(held, note(.15f, 1), note(.45f, 1), note(.75f, lastFlags)))
                .withMeterChanges(List.of(new ScoreMeterChange(0, 3, 8)));
    }

    private static byte[] raster(int y) {
        byte[] pixels = new byte[W * H];
        Arrays.fill(pixels, (byte) 255);
        for (int dy = -4; dy <= 4; dy++) for (int dx = -4; dx <= 4; dx++)
            if (dx * dx + dy * dy <= 18) pixels[(y + dy) * W + 99 + dx] = 0;
        return pixels;
    }

    @Test public void wholePulseRequiresTwoViewsOfTheDot() {
        var input = page(1);
        var result = DottedOpenChordInk.apply(input, null, raster(158), raster(157), W, H, STAFFS);
        assertEquals(1, result.notes().get(0).augmentationDots());
        assertEquals(0, result.notes().get(1).augmentationDots());
        assertSame(input, DottedOpenChordInk.apply(input, null, raster(158), raster(130), W, H, STAFFS));
    }

    @Test public void rejectAnIncompleteRhythmOrAnOffAxisMark() {
        var input = page(2);
        assertSame(input, DottedOpenChordInk.apply(input, null, raster(158), raster(158), W, H, STAFFS));
        var full = page(1);
        assertSame(full, DottedOpenChordInk.apply(full, null, raster(167), raster(167), W, H, STAFFS));
    }
}
