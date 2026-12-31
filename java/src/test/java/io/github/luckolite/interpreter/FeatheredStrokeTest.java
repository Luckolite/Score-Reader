// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.*;
import org.junit.Test;
import static org.junit.Assert.*;

public class FeatheredStrokeTest {
    private static boolean captures(boolean soft, boolean straight, byte label, boolean missingEnd) {
        int w = 480, h = 240;
        byte[] gray = new byte[w * h], labels = new byte[w * h];
        Arrays.fill(gray, (byte) 255);
        for (int x = 65; x <= 415; x++) {
            double t = (x - 240) / 175.0;
            int y = (int) Math.round(166 + (straight ? 0 : 30 * (1 - t * t)));
            int radius = Math.min(4, 1 + Math.min(x - 65, 415 - x) / 6);
            for (int dy = -radius; dy <= radius; dy++) {
                int at = (y + dy) * w + x;
                gray[at] = (byte) (soft ? 90 + 6 * dy * dy : 90);
                labels[at] = label;
            }
        }
        var track = StaffPitchTrack.fromVerifiedSamples(
                List.of(new float[] {0, 135, 15}, new float[] {w - 1, 135, 15}));
        var heads = new ArrayList<PrintedSlurOwners.Head>();
        for (int i = 0; i < (missingEnd ? 5 : 6); i++)
            heads.add(new PrintedSlurOwners.Head(i, 60 + i * 72, 151, 0, 1, 0, i * 480L, 60 + i));
        var frame = new PrintedSlurPageCapture.Frame<>(0, 0, w - 1, h - 1, track, heads);
        var result = PrintedSlurPageCapture.capture(0, 6, gray, labels, w, h, List.of(frame), Set.of());
        assertFalse(result.limitReached());
        return !result.source().spans().isEmpty();
    }

    @Test public void resamplingRetainsLongPhrase() {
        assertTrue(captures(true, false, OmrMeasurePostProcessor.SYMBOL, false));
    }

    @Test public void straightOrUnownedInkDoesNotSupplyPhrase() {
        assertFalse(captures(true, true, OmrMeasurePostProcessor.SYMBOL, false));
        assertFalse(captures(true, false, OmrMeasurePostProcessor.NOTEHEAD, false));
        assertFalse(captures(true, false, OmrMeasurePostProcessor.SYMBOL, true));
        assertFalse(captures(false, false, OmrMeasurePostProcessor.SYMBOL, false));
    }
}
