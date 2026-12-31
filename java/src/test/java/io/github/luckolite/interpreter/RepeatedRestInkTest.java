// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.Arrays;
import java.util.List;
import org.junit.Test;
import static org.junit.Assert.*;

public class RepeatedRestInkTest {
    private static final int W = 360, H = 100;

    private static ScoreRestEvent rest(int x, double duration) {
        return new ScoreRestEvent(0, (float) x / W, .5f, .48f, 0, 2, duration);
    }

    private static void glyph(byte[] ink, int x, boolean tail) {
        for (int y = 0; y < (tail ? 48 : 32); y++) {
            int pos = (26 + y) * W + x;
            if (y % 16 >= 3 && y % 16 < 13 && y < 32) {
                int left = y < 16 ? -4 : -9;
                Arrays.fill(ink, pos + left, pos + left + 12, (byte) 0);
            }
            int stem = 8 - y / 5;
            Arrays.fill(ink, pos + stem - 2, pos + stem + 2, (byte) 0);
        }
    }

    private static List<ScoreRestEvent> read(boolean complete, boolean blank) {
        byte[] ink = new byte[W * H];
        Arrays.fill(ink, (byte) 255);
        for (int x : new int[]{45, 95, 145}) glyph(ink, x, true);
        if (!blank) glyph(ink, 196, complete);
        glyph(ink, 250, false);
        var original = new SixteenthRestDetector.Detection(
                List.of(rest(45, .25), rest(95, .5), rest(145, .25), rest(250, .5)), List.of());
        return RawBeamedTwoBulbRests.repeated(original, ink, W, H,
                List.of(new MeasureRegion(0, 1, 0, 1))).rests();
    }

    @Test public void aPrintedTailDistinguishesARepeatedSignFromAnEighth() {
        var rests = read(true, false);
        assertEquals(5, rests.size());
        assertEquals(.25, rests.get(1).durationBeats(), 0);
        assertEquals(.25, rests.get(3).durationBeats(), 0);
        assertEquals(.5, rests.get(4).durationBeats(), 0);
    }

    @Test public void partialGlyphAndUnmarkedSlotNeverCompleteFromSpacingAlone() {
        assertEquals(4, read(false, false).size());
        assertEquals(4, read(false, true).size());
    }
}
