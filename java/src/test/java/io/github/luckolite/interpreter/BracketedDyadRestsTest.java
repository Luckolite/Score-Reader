// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import static org.junit.Assert.*;
import java.util.Arrays;
import java.util.List;
import org.junit.Test;

public final class BracketedDyadRestsTest {
    private static final int W = 196, H = 200, G = 12, X = 96, Y = 80;

    private static byte[] draw(boolean leading, boolean trailing, boolean secondBulb) {
        var page = new byte[W * H];
        Arrays.fill(page, (byte) 255);
        for (int x = 10; x < W - 10; x++) {
            int center = Y + Math.round((x - X) * .10f);
            for (int i = -2; i <= 2; i++) for (int dy = -1; dy <= 1; dy++) page[(center + i * G + dy) * W + x] = 0;
        }
        if (leading) hook(page, 60, 76);
        if (trailing) hook(page, 138, 84);
        if (secondBulb) hook(page, 143, 72);
        return page;
    }

    private static void hook(byte[] page, int x, int y) {
        for (int j = y - 8; j < y; j++)
            Arrays.fill(page, j * W + x - 7, j * W + x + 3, (byte) 0);
        for (int t = 1; t < G - 1; t++)
            page[(y + t) * W + x - Math.round(.66f * t)] = 0;
    }

    private static List<ScoreRestEvent> read(byte[] raw) {
        return OmrScoreInterpreter.registeredQuarterFlanks(draw(true, true, false), raw, W, H,
                13.2f, X, Y + 18, 1, 0, new MeasureRegion(44f / W, 148f / W, .1f, .9f));
    }

    @Test public void tiltedBarWithClosingHookNearBarline() {
        var pair = read(draw(true, true, false));
        assertEquals(2, pair.size());
        assertEquals(.5, pair.get(0).durationBeats(), 0);
        assertEquals(.5, pair.get(1).durationBeats(), 0);
        assertEquals(16f / 104, pair.get(0).positionInMeasure(), .03);
        assertEquals(94f / 104, pair.get(1).positionInMeasure(), .03);
    }

    @Test public void incompleteOrAmbiguousHooksCannotSupplyTime() {
        assertTrue(read(draw(false, true, false)).isEmpty());
        assertTrue(read(draw(true, false, false)).isEmpty());
        assertTrue(read(draw(true, true, true)).isEmpty());
    }
}
