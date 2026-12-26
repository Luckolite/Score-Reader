// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import static org.junit.Assert.*;
import java.util.Arrays;
import org.junit.Test;

public final class CroppedFlagReviewTest {
    @Test public void downstemNeedsItsOwnShaftAndReturn() {
        int w = 280, h = 170;
        byte[] ink = new byte[w * h];
        Arrays.fill(ink, (byte) 255);
        var frame = new StaffGeometryReview.Pair(0, 0, 16f / h, 16f / w, 70, w, ink);
        var note = new ScoreNoteEvent(0, .5f, 4, 0, 2, 48f / h, false, 0, 1,
                ScoreNoteEvent.ACCIDENTAL_FROM_KEY, 0).withStemDirection(-1);
        for (int y = 48; y <= 106; y++) Arrays.fill(ink, y * w + 119, y * w + 122, (byte) 0);
        assertFalse(RecognitionReview.visibleFlag(frame, 129d / w, note));
        for (int d = 0; d <= 34; d++) {
            int x = 120 + Math.round(19 * (float) Math.sin(Math.PI * d / 34));
            Arrays.fill(ink, (106 - d) * w + x, (106 - d) * w + x + 3, (byte) 0);
        }
        assertTrue(RecognitionReview.visibleFlag(frame, 129d / w, note));
        assertFalse(RecognitionReview.visibleFlag(frame, 145d / w, note));
        for (int y = 53; y < 76; y++) Arrays.fill(ink, y * w + 119, y * w + 122, (byte) 255);
        assertFalse(RecognitionReview.visibleFlag(frame, 129d / w, note));
    }

    @Test public void aClippedCornerMustContinueIntoAHead() {
        int w = 120, edge = 83;
        byte[] ink = new byte[w * w];
        Arrays.fill(ink, (byte) 255);
        var frame = new StaffGeometryReview.Pair(.4f, .8f, .1f, .1f, 60, w, ink);
        var note = new ScoreNoteEvent(0, .5f, 3, 0, 2, .5f, false, 0, 2,
                ScoreNoteEvent.ACCIDENTAL_FROM_KEY, 0).withStemDirection(1);
        for (int i = 1; i <= 3; i++) {
            int at = (60 + i) * w + edge;
            Arrays.fill(ink, at - i + 1, at + 10, (byte) 30);
        }
        assertTrue(RecognitionReview.clearDotSpace(frame, .5, note));
        ink[62 * w + edge + 4] = (byte) 255;
        assertFalse(RecognitionReview.clearDotSpace(frame, .5, note));
        ink[62 * w + edge + 4] = 30;
        ink[60 * w + edge - 5] = 30;
        assertFalse(RecognitionReview.clearDotSpace(frame, .5, note));
    }
}
