// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.Arrays;
import java.util.List;
import org.junit.Test;
import static org.junit.Assert.*;

/** Original synthetic metronome marks with controlled flag and dot counts. */
public class PrintedPulseTest {
    static void quarter(byte[] page, int width, int equals, int top) {
        int stem = equals - 10;
        for (int y = top - 17; y <= top + 13; y++)
            Arrays.fill(page, y * width + stem - 1, y * width + stem + 1, (byte) 0);
        for (int y = -4; y <= 4; y++)
            for (int x = -6; x <= 6; x++)
                if (4*x*x + 9*y*y <= 144) page[(top + 13 + y) * width + stem - 6 + x] = 0;
    }

    private static List<ScoreTempoChange> read(int flags, int dots, int rate, String text) {
        int w = 360, h = 240;
        byte[] page = new byte[w*h];
        Arrays.fill(page, (byte) 255);
        if (flags >= 0) {
            quarter(page, w, 104, 42);
            for (int i = 0; i < flags; i++)
                for (int x = 94; x < 104; x++)
                    for (int y = 25; y <= 27; y++)
                        page[(y + (x - 94) / 2 + i * 7) * w + x] = 0;
            for (int dot = 0; dot < dots; dot++)
                for (int y = 53; y < 57; y++)
                    Arrays.fill(page, y*w + 108 + dot*9, y*w + 112 + dot*9, (byte) 0);
        }
        for (int y : new int[]{48, 54}) Arrays.fill(page, y*w + 129, y*w + 142, (byte) 0);
        var token = new MeasureNumberReconciler.NumberToken(rate, 147f/w, 42f/h, 177f/w, 60f/h);
        var words = List.of(new PlayingTechniqueDetector.Word(text, 147f/w, 42f/h, 177f/w, 60f/h));
        return TempoChangeDetector.detectWithWords(List.of(token), words, page, w, h,
                List.of(new MeasureRegion(.15f, .9f, .29f, .52f)));
    }

    @Test public void unsupportedOrMissingPulseIsNotAQuarter() {
        assertTrue(read(-1, 0, 128, "128").isEmpty());
        assertTrue(read(-1, 0, 128, "129 BPM").isEmpty());
        assertEquals(List.of(new ScoreTempoChange(0, 0, 128)), read(-1, 0, 128, "= 128 BPM"));
        assertTrue(read(3, 0, 80, "80").isEmpty());
    }

    @Test public void flagsAndAugmentationDotsPreserveThePrintedUnit() {
        for (int flags = 0; flags <= 3; flags++) {
            for (int dots = 0; dots <= 2; dots++) {
                double pulse = (dots == 0 ? 1 : dots == 1 ? 1.5 : 1.75) / (1 << flags);
                assertEquals("flags " + flags + ", dots " + dots,
                        List.of(new ScoreTempoChange(0, 0, pulse * 128, pulse)),
                        read(flags, dots, 128, "128"));
            }
        }
    }

    @Test
    public void letterAndNumeralCountersDoNotSetPlaybackRate() {
        int w = 320, h = 180;
        for (boolean doubleLoop : new boolean[]{false, true}) {
            byte[] page = new byte[w * h];
            Arrays.fill(page, (byte) 255);
            // A short upright with a closed right loop, or two stacked counters.
            for (int y = 40; y <= 59; y++) {
                int start = y * w + 68;
                Arrays.fill(page, start, start + 3, (byte) 0);
                if (doubleLoop || y >= 48) {
                    Arrays.fill(page, start + 11, start + 14, (byte) 0);
                    if (y < 42 || y >= 48 && y <= 50 || y >= 58)
                        Arrays.fill(page, start, start + 14, (byte) 0);
                }
            }
            for (int y : new int[]{46, 47, 53, 54})
                Arrays.fill(page, y*w + 92, y*w + 105, (byte) 0);
            var token = new MeasureNumberReconciler.NumberToken(
                    128, 110f/w, 42f/h, 140f/w, 60f/h);
            var measures = List.of(new MeasureRegion(.15f, .9f, .4f, .82f));
            assertTrue(TempoChangeDetector.detect(List.of(token), page, w, h, measures).isEmpty());
        }
    }
}
