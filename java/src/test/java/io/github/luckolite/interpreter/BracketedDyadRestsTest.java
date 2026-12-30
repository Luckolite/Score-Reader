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

    @Test public void anchorsBothRestsToVerifiedColumns() {
        var both = draw(true, true, false);
        var bar = new MeasureRegion(44f / W, 170f / W, .1f, .9f);
        var pair = OmrScoreInterpreter.registeredColumnRests(both, both.clone(), W, H, G,
                X, Y + 2 * G, 162, .10f, 0, bar, true);
        assertEquals(2, pair.size());
        assertEquals(16f / 126, pair.get(0).positionInMeasure(), .03);
        assertEquals(94f / 126, pair.get(1).positionInMeasure(), .03);
        for (var missing : new byte[][]{draw(false, true, false), draw(true, false, false)}) {
            assertTrue(OmrScoreInterpreter.registeredColumnRests(both, missing, W, H, G,
                    X, Y + 2 * G, 162, .10f, 0, bar, true).isEmpty());
            assertTrue(OmrScoreInterpreter.registeredColumnRests(missing, both, W, H, G,
                    X, Y + 2 * G, 162, .10f, 0, bar, true).isEmpty());
        }
    }

    @Test public void rechecksTheColumnScaleOnBothRasters() {
        byte[] page = draw(false, false, false);
        float predicted = 12.7f;
        assertEquals(G, OmrScoreInterpreter.dyadRuleGap(page, page.clone(), W, H,
                42, 99, 159, predicted, .1f, 0), .3);
        byte[] blank = new byte[page.length];
        Arrays.fill(blank, (byte) 255);
        assertEquals(0, OmrScoreInterpreter.dyadRuleGap(page, blank, W, H,
                42, 99, 159, predicted, .1f, 0), 0);
        assertEquals(0, OmrScoreInterpreter.dyadRuleGap(blank, page, W, H,
                42, 99, 159, predicted, .1f, 0), 0);
    }

    @Test public void repeatedStaccatosMustBeSeparateAndLevel() {
        byte[] page = new byte[W * H];
        Arrays.fill(page, (byte) 242);
        for (int y = Y + 10; y < Y + 15; y++)
            Arrays.fill(page, y * W + X - 6, y * W + X - 2, (byte) 22);
        assertFalse(OmrScoreInterpreter.twinStaccatos(page, W, H, X, Y, G));
        for (int y = Y + 10; y < Y + 15; y++)
            Arrays.fill(page, y * W + X + 2, y * W + X + 6, (byte) 22);
        assertTrue(OmrScoreInterpreter.twinStaccatos(page, W, H, X, Y, G));
        assertFalse(OmrScoreInterpreter.twinStaccatos(page, W, H, X + G, Y, G));
        Arrays.fill(page, (Y + 12) * W + X - 2, (Y + 12) * W + X + 2, (byte) 22);
        assertFalse(OmrScoreInterpreter.twinStaccatos(page, W, H, X, Y, G));
    }

    @Test public void slashNeedsBothWingsInThePrintedDirection() {
        for (int tilt : new int[]{-1, 0, 1}) {
            byte[] page = new byte[W * H];
            Arrays.fill(page, (byte) 240);
            for (int y = Y - 3 * G; y < Y; y++) page[y * W + X] = 20;
            for (int x = -6; x <= 6; x++) {
                int center = Y - 22 + tilt * x / 2;
                for (int y = center - 2; y <= center + 2; y++) page[y * W + X + x] = 20;
                if (x == 0) assertFalse(OmrScoreInterpreter.slashedRepeat(page, W, H, X, Y, G));
            }
            assertEquals(tilt == -1, OmrScoreInterpreter.slashedRepeat(page, W, H, X, Y, G));
            assertFalse(OmrScoreInterpreter.slashedRepeat(page, W, H, 1, Y, G));
        }
    }
}
