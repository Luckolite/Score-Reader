// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import static org.junit.Assert.*;
import java.util.Arrays;
import org.junit.Test;

public final class TwinFlagReviewTest {
    private static boolean read(int g, int direction, boolean second, boolean shaft, boolean bridge) {
        int w = 18 * g, x = w / 2, y = w / 2;
        int axis = x + direction * Math.round(.55f * g);
        int end = y - direction * Math.round(3.5f * g);
        var gray = new byte[w * w];
        Arrays.fill(gray, (byte) 250);
        if (shaft) for (int i = end; i != y; i += direction)
            gray[i * w + axis] = 0;
        for (int col = 1; col <= g; col++) {
            for (int r = 0; r < 3 * g; r++) {
                double phase = (r - col) / (double) g;
                if (phase > .1 && phase < .44 || second && phase > .91 && phase < 1.24
                        || bridge && phase > .42 && phase < .95)
                    gray[(end + direction * r) * w + axis + col] = 0;
            }
        }
        // A staff rule through a lone flag does not form a second hook.
        int rule = (end + direction * Math.round(1.55f * g)) * w;
        Arrays.fill(gray, rule, rule + w, (byte) 40);
        var frame = new StaffGeometryReview.Pair(.4f, .8f, g / (float) w, g / (float) w, 65, w, gray);
        var note = new ScoreNoteEvent(0, .5f, 3, 0, 2, .5f, false, 0, 2,
                ScoreNoteEvent.ACCIDENTAL_FROM_KEY, 0).withStemDirection(direction);
        return RecognitionReview.twinFlag(frame, .5, note);
    }

    @Test public void twoRibbonsNeedOneStemAndAnOpenSeam() {
        for (int gap : new int[]{10, 13, 15, 20}) for (int sign : new int[]{-1, 1}) {
            assertTrue(read(gap, sign, true, true, false));
            assertFalse(read(gap, sign, false, true, false));
            assertFalse(read(gap, sign, true, false, false));
            assertFalse(read(gap, sign, true, true, true));
        }
    }

    @Test public void invalidOrCroppedStaffCannotProveFlags() {
        var note = new ScoreNoteEvent(0, .5f, 3, 0, 2, .5f, false, 0, 2,
                ScoreNoteEvent.ACCIDENTAL_FROM_KEY, 0);
        var missing = new StaffGeometryReview.Pair(.4f, .8f, .1f, .1f, 65, 120, null);
        var cropped = new StaffGeometryReview.Pair(.4f, .8f, .1f, .1f, 65, 120, new byte[120 * 24]);
        for (int direction : new int[]{-1, 1}) {
            var n = note.withStemDirection(direction);
            assertFalse(RecognitionReview.twinFlag(missing, .5, n));
            assertFalse(RecognitionReview.twinFlag(cropped, .5, n));
        }
    }
}
