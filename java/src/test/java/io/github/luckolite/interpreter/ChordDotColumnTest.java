// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertSame;

import java.util.Arrays;
import java.util.List;
import org.junit.Test;

public class ChordDotColumnTest {
    private static final int W = 400, H = 200;
    private static final List<PlayingTechniqueDetector.Staff> STAFFS =
            List.of(new PlayingTechniqueDetector.Staff(60, 140, 20, 0, 1));

    private static ScoreNoteEvent note(float x, int y, int step, int stem) {
        return new ScoreNoteEvent(0, x, step, 0, 1, y / (float) H, false, 0, 0,
                ScoreNoteEvent.ACCIDENTAL_FROM_KEY, 1).withStemDirection(stem);
    }

    private static ScorePageInterpretation source(int stem) {
        return new ScorePageInterpretation(List.of(new MeasureRegion(0, 1, 0, 1)), List.of(
                note(.2f, 70, 7, 1), note(.2f, 90, 5, 1), note(.2f, 130, 1, 0),
                note(.325f, 90, 5, stem)));
    }

    private static byte[] draw(int radius, boolean shaft) {
        byte[] image = new byte[W * H];
        Arrays.fill(image, (byte) 255);
        if (shaft) for (int y = 50; y <= 130; y++) image[W * y + 91] = 0;
        for (int y : new int[] {70, 90, 130}) {
            int r = y == 90 ? radius : 4;
            for (int dy = -r; dy <= r; dy++)
                Arrays.fill(image, (y + dy) * W + 130 - r, (y + dy) * W + 131 + r, (byte) 0);
        }
        return image;
    }

    @Test public void requireAColumnOfDotsAndASharedShaft() {
        var page = source(0);
        var dots = draw(4, true);
        var result = DottedOpenChordInk.apply(page, null, dots, dots.clone(), W, H, STAFFS);
        assertEquals(3, result.notes().size());
        for (var n : result.notes()) assertEquals(1, n.augmentationDots());
        assertSame(page, DottedOpenChordInk.apply(page, null, dots, draw(4, false), W, H, STAFFS));
    }

    @Test public void retainFullHeadsAndStemmedAttacks() {
        var page = source(0);
        var dots = draw(4, true);
        assertSame(page, DottedOpenChordInk.apply(page, null, dots, draw(10, true), W, H, STAFFS));
        var stemmed = source(-1);
        assertSame(stemmed, DottedOpenChordInk.apply(stemmed, null, dots, dots.clone(), W, H, STAFFS));
    }
}
