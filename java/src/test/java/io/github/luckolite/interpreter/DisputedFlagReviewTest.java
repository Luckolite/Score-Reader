// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import static org.junit.Assert.*;
import java.util.Arrays;
import java.util.List;
import org.junit.Test;

public final class DisputedFlagReviewTest {
    private static ScorePageInterpretation column(int upper, int beats) {
        var first = new ScoreNoteEvent(0, .5f, 3, 1, 2, .75f, false, 0, 2, 2, 0).withStemDirection(1);
        var second = new ScoreNoteEvent(0, .5f, upper, 1, 2, .70f, false, 0, 2, 2, 0).withStemDirection(1);
        var pocket = new ScoreNoteEvent(0, .5f, 8, 1, 2, .5f, false, 0, 0, 2, 4);
        return new ScorePageInterpretation(List.of(new MeasureRegion(.1f, .9f, .1f, .9f)),
                List.of(first, second, pocket)).withMeterChanges(List.of(new ScoreMeterChange(0, beats, 4)));
    }

    @Test public void aPlayableWholeOrMissingDyadCannotTriggerReview() throws Exception {
        var method = RecognitionReview.class.getDeclaredMethod("disputedHook", ScorePageInterpretation.class);
        method.setAccessible(true);
        assertEquals(2, method.invoke(null, column(4, 3)));
        assertEquals(-1, method.invoke(null, column(4, 4)));
        assertEquals(-1, method.invoke(null, column(3, 3)));
        assertEquals(-1, method.invoke(null, column(5, 3)));
    }

    @Test public void requireTwoReturnsAClearFlankAndAContinuousShaft() throws Exception {
        var method = RecognitionReview.class.getDeclaredMethod("onDoubleHook",
                StaffGeometryReview.Pair.class, ScorePageInterpretation.class, int.class);
        method.setAccessible(true);
        var page = column(4, 3);
        var image = new byte[120 * 100];
        Arrays.fill(image, (byte) 255);
        var frame = new StaffGeometryReview.Pair(.25f, .7f, .10f, 10f / 120, 50, 120, image);
        for (int y = 36; y <= 75; y++) image[120 * y + 60] = 0;
        for (int rail = 0; rail < 2; rail++) {
            for (int x = 1; x < 10; x++)
                for (int thick = 0; thick < 3; thick++)
                    image[(38 + 8 * rail + x + thick) * 120 + 60 + x] = 0;
            assertEquals(rail == 1, method.invoke(null, frame, page, 2));
        }
        image[48 * 120 + 56] = 0;
        assertEquals(false, method.invoke(null, frame, page, 2));
        image[48 * 120 + 56] = (byte) 255;
        image[60 * 120 + 60] = (byte) 255;
        assertEquals(false, method.invoke(null, frame, page, 2));
    }
}
