// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import static org.junit.Assert.*;
import java.util.Arrays;
import org.junit.Test;

public final class FollowingHeadDotReviewTest {
    @Test public void edgeInkNeedsAFullExternalBodyAndNoSeparateDot() {
        for (int g : new int[]{9, 12, 17, 24}) for (int sign : new int[]{-1, 1}) {
            int w = 10 * g, y = w / 2, right = y + Math.round(1.9f * g);
            int reach = Math.round(.55f * g);
            byte[] paper = new byte[w * w];
            Arrays.fill(paper, (byte) 255);
            var frame = new StaffGeometryReview.Pair(.4f, .8f, .1f, .1f, 60, w, paper);
            var note = new ScoreNoteEvent(0, .5f, 3, 0, 2, .5f, false, 0, 2, 2, 0)
                    .withStemDirection(sign);
            for (int dy = -g / 2; dy <= g / 2; dy++) {
                int edge = (y + dy) * w + right;
                Arrays.fill(paper, edge - g / 4, edge + reach + 1, (byte) 40);
            }
            assertTrue(RecognitionReview.clearDotSpace(frame, .5, note));
            paper[y * w + right + 2] = (byte) 255;
            assertFalse(RecognitionReview.clearDotSpace(frame, .5, note));
            paper[y * w + right + 2] = 40;
            for (int dy = -1; dy <= 1; dy++) paper[(y + dy) * w + right - g / 2] = 20;
            assertFalse(RecognitionReview.clearDotSpace(frame, .5, note));
            Arrays.fill(paper, (byte) 255);
            for (int dy = -1; dy <= 1; dy++) {
                int edge = (y + dy) * w + right;
                Arrays.fill(paper, edge - 1, edge + 2, (byte) 50);
            }
            assertFalse(RecognitionReview.clearDotSpace(frame, .5, note));
        }
    }

    @Test public void onePaleEdgeIsOnlyPartOfASolidFollowingHead() {
        int w = 160, y = 80, right = y + Math.round(1.9f * 16);
        var ink = new byte[w * w];
        Arrays.fill(ink, (byte) 255);
        var frame = new StaffGeometryReview.Pair(.4f, .8f, .1f, .1f, 60, w, ink);
        var note = new ScoreNoteEvent(0, .5f, 3, 0, 2, .5f, false, 0, 2, 2, 0).withStemDirection(1);
        for (int dy = -5; dy <= 5; dy++) {
            int edge = (y + dy) * w + right;
            Arrays.fill(ink, edge - 4, edge + 12, (byte) 30);
            ink[edge - 5] = (byte) 175;
        }
        assertTrue(RecognitionReview.clearDotSpace(frame, .5, note));
        ink[y * w + right - 5] = 50;
        assertFalse(RecognitionReview.clearDotSpace(frame, .5, note));
        ink[y * w + right - 5] = (byte) 175;
        ink[y * w + right - 8] = 40;
        assertFalse(RecognitionReview.clearDotSpace(frame, .5, note));
    }
}
