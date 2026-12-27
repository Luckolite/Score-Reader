// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import java.util.Arrays;
import java.util.List;
import org.junit.Test;

public class HollowPairReviewTest {
    private static final int W = 400, H = 210;
    private static final byte[] EMPTY = new byte[0];

    private static byte[] paper() {
        var image = new byte[W * H];
        Arrays.fill(image, (byte) 255);
        for (int staff : new int[]{34, 130}) {
            for (int y = staff; y <= staff + 48; y += 12)
                Arrays.fill(image, y * W + 8, y * W + W - 8, (byte) 0);
        }
        return image;
    }

    private static void hollow(byte[] image, int x, int y, int center) {
        for (int j = -5; j <= 5; j++) for (int i = -7; i <= 7; i++) {
            double r = i * i / 49.0 + j * j / 25.0;
            if (r <= 1) image[(y + j) * W + x + i] = (byte) (r < .50 ? center : 0);
        }
    }

    private static ScoreNoteEvent head(int x, int y, int step) {
        return new ScoreNoteEvent(0, (x - 40f) / 320, step, 0, 2, (float) y / H,
                false, 0, 0, ScoreNoteEvent.ACCIDENTAL_FROM_KEY, ScoreNoteEvent.DURATION_HALF);
    }

    private static ScorePageInterpretation page(ScoreNoteEvent... heads) {
        return new ScorePageInterpretation(List.of(new MeasureRegion(.1f, .9f, .1f, .9f)), List.of(heads));
    }

    @Test
    public void displacedPairNeedsTwoStablePocketsAndOneSurvivingOwner() {
        var raw = paper();
        var low = head(180, 64, 3);
        var high = head(194, 58, 4);
        var single = page(low);
        hollow(raw, 180, 64, 255);
        assertTrue(PitchContextReview.Hollow.inspect(single, raw, W, H).isEmpty());
        hollow(raw, 194, 58, 123);
        assertTrue(PitchContextReview.Hollow.inspect(single, raw, W, H).isEmpty());
        hollow(raw, 194, 58, 255);
        assertEquals(List.of(0), PitchContextReview.Hollow.inspect(single, raw, W, H));
        assertTrue(PitchContextReview.Hollow.inspect(page(low, high), raw, W, H).isEmpty());
        assertTrue(PitchContextReview.Hollow.inspect(page(), raw, W, H).isEmpty());
    }

    @Test
    public void acceptedRereadDoesNotInheritAnOldWarning() {
        var image = paper();
        hollow(image, 180, 64, 255);
        hollow(image, 180, 52, 255);
        var first = page(head(180, 64, 3));
        var second = page(head(180, 64, 3), head(180, 52, 5));
        var review = new PitchContextReview.Hollow();
        review.observe(first, image, W, H);
        review.add(first, List.of(0));
        assertEquals(List.of(0), review.selected(first));
        assertTrue(review.selected(second).isEmpty());
        assertTrue(PitchContextReview.Hollow.inspect(first, null, W, H).isEmpty());
        assertTrue(PitchContextReview.Hollow.inspect(first, EMPTY, W, H).isEmpty());
    }
}
