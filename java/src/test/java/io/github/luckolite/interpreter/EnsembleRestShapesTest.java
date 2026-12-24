// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.Arrays;
import java.util.List;
import org.junit.Test;
import static org.junit.Assert.*;

public class EnsembleRestShapesTest {
    private static List<ScoreRestEvent> read(int[] widths, boolean dot, List<ScoreRestEvent> existing) {
        int w = 200, h = 360;
        byte[] labels = new byte[w * h];
        byte[] image = new byte[w * h];
        Arrays.fill(image, (byte) 255);
        var staffs = List.of(new SixteenthRestDetector.Staff(20, 100, 20, 0, 3),
                new SixteenthRestDetector.Staff(140, 220, 20, 1, 3),
                new SixteenthRestDetector.Staff(260, 340, 20, 2, 3));
        int band = widths[0] == 20 ? 6 : 10;
        for (int i = 0; i < band * 6; i++) {
            int n = widths[i / band];
            int at = (60 - band * 3 + i) * w + 100 - n / 2;
            Arrays.fill(labels, at, at + n, OmrMeasurePostProcessor.STEM_OR_REST);
            Arrays.fill(image, at, at + n, (byte) 0);
        }
        if (dot) for (int y = 50; y < 58; y++) Arrays.fill(image, y*w+119, y*w+126, (byte) 0);
        return EnsembleRestShapes.recover(existing, List.of(), List.of(new MeasureRegion(0, 1, 0, 1)),
                staffs, labels, image, w, h);
    }

    @Test public void dottedQuarterRequiresCompactInk() {
        int[] quarter = {5, 11, 13, 6, 18, 6};
        assertEquals(1, read(quarter, false, List.of()).get(0).durationBeats(), 0);
        assertEquals(1.5, read(quarter, true, List.of()).get(0).durationBeats(), 0);
        assertTrue(read(new int[]{12, 13, 13, 13, 12, 3}, false, List.of()).isEmpty());
    }

    @Test public void requireIndependentEighthAndAvoidDuplicates() {
        int[] eighth = {20, 15, 7, 5, 4, 4};
        var peer = new ScoreRestEvent(0, .5f, .5f, .10f, 1, 3, .5);
        assertTrue(read(eighth, false, List.of()).isEmpty());
        var paired = read(eighth, false, List.of(peer));
        assertEquals(2, paired.size());
        assertSame(paired, read(eighth, false, paired));
    }
}
