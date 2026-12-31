// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.Arrays;
import java.util.List;
import org.junit.Test;
import static org.junit.Assert.*;

public class UpperRuleRestTest {
    private static final int W = 480, H = 300;
    private static final List<MeasureRegion> BARS = List.of(
            new MeasureRegion(0, .5f, 0, 1), new MeasureRegion(.5f, 1, 0, 1));
    private static final List<SixteenthRestDetector.Staff> STAFF =
            List.of(new SixteenthRestDetector.Staff(60, 140, 20, 1, 2));

    private static void block(byte[] p, int x, int y, int width, int height) {
        for (int row = y; row < y + height; row++)
            Arrays.fill(p, row * W + x, row * W + x + width, (byte) 0);
    }

    private static byte[] paper() {
        byte[] p = new byte[W * H];
        Arrays.fill(p, (byte) 255);
        return p;
    }

    private static int exchange(boolean foot, boolean next, boolean duplicate) {
        byte[] p = paper();
        block(p, 108, 43, 8, 7);
        block(p, 120, 50, 4, 7);
        if (foot) for (int k = 4; k <= 17; k++)
            block(p, 118 - Math.round(k * .35f), 60 + k, 3, 1);
        var hold = new ScoreNoteEvent(0, .5f, 2, 1, 2, .4f, false, 0, 2).withBeamAndStem(0, 0, 2);
        var run = new ScoreNoteEvent(0, .8f, 5, 1, 2, .3f, false, 0, 2).withBeamAndStem(1, 0, 0);
        var rest = new ScoreRestEvent(0, .485f, .2f, .13f, 1, 2, .5);
        return PrintedEighthRestRecovery.exchanges(next ? List.of(hold, run) : List.of(hold),
                duplicate ? List.of(rest) : List.of(), BARS, STAFF, p, p.clone(), W, H).size();
    }

    @Test public void separateRestNeedsTailAndFollowingRun() {
        assertEquals(1, exchange(true, true, false));
        assertEquals(0, exchange(false, true, false));
        assertEquals(0, exchange(true, false, false));
        assertEquals(0, exchange(true, true, true));
    }

    private static int suffix(boolean cap, boolean text, int y) {
        byte[] p = paper();
        if (cap) block(p, 113, y - 14, 16, 3);
        if (text) for (int x = 60; x <= 100; x += 12) block(p, x, y - 4, 3, 20);
        var rest = new ScoreRestEvent(0, .5f, y / (float) H, .1f, 1, 2, .5);
        return PrintedEighthRestRecovery.withoutAttachedFlags(List.of(rest), List.of(),
                BARS, STAFF, p, p.clone(), W, H).size();
    }

    @Test public void rejectOnlyFlatSuffixOnTextLineFarBelowStaff() {
        assertEquals(0, suffix(true, true, 220));
        assertEquals(1, suffix(false, true, 220));
        assertEquals(1, suffix(true, false, 220));
        assertEquals(1, suffix(true, true, 140));
    }

    private static int natural(boolean foot, int accidental) {
        byte[] p = paper();
        block(p, 239, 90, 15, 6);
        if (foot) block(p, 243, 120, 4, 7);
        var hold = new ScoreNoteEvent(1, .17f, 6, 1, 2, 84f / H, false, 0, 2, accidental, 0)
                .withBeamAndStem(0, 0, 4);
        var rest = new ScoreRestEvent(1, .01f, 110f / H, .13f, 1, 2, .5);
        return PrintedEighthRestRecovery.withoutAttachedFlags(List.of(rest), List.of(hold),
                BARS, STAFF, p, p.clone(), W, H).size();
    }

    @Test public void naturalFragmentNeedsWrittenSignAndBlankFoot() {
        assertEquals(0, natural(false, ScoreNoteEvent.ACCIDENTAL_NATURAL));
        assertEquals(1, natural(true, ScoreNoteEvent.ACCIDENTAL_NATURAL));
        assertEquals(1, natural(false, ScoreNoteEvent.ACCIDENTAL_FROM_KEY));
    }
}
