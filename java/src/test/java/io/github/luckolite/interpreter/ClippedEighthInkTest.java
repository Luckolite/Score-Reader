// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.Arrays;
import java.util.List;
import org.junit.Test;
import static org.junit.Assert.*;

public class ClippedEighthInkTest {
    private static final int W = 480, H = 200;
    private static final List<MeasureRegion> BARS = List.of(
            new MeasureRegion(0, .5f, 0, 1), new MeasureRegion(.5f, 1, 0, 1));
    private static final List<SixteenthRestDetector.Staff> STAFF =
            List.of(new SixteenthRestDetector.Staff(60, 140, 20, 1, 2));

    private static void block(byte[] p, int x, int y, int width, int height) {
        for (int row = y; row < y + height; row++)
            Arrays.fill(p, row * W + x, row * W + x + width, (byte) 0);
    }

    private static int ending(boolean foot, boolean silent, boolean printedBar) {
        byte[] p = new byte[W * H];
        Arrays.fill(p, (byte) 255);
        if (printedBar) block(p, 239, 60, 3, 81);
        block(p, 242, 87, 15, 7);
        block(p, 254, 95, 4, 14);
        if (foot) block(p, 249, 109, 4, 10);
        var tail = new ScoreRestEvent(0, .85f, .55f, .27f, 1, 2);
        var full = ScoreRestEvent.fullMeasure(1, .5f, .42f, .05f, 1, 2);
        var note = new ScoreNoteEvent(0, .65f, 3, 1, 2, .5f, false, 0, 2);
        return PrintedEighthRestRecovery.exchanges(List.of(note), silent ? List.of(tail, full) : List.of(tail),
                BARS, STAFF, p, p.clone(), W, H).size();
    }

    @Test public void lateBulbNeedsATailAClosingBarAndProvedSilence() {
        assertEquals(1, ending(true, true, true));
        assertEquals(0, ending(false, true, true));
        assertEquals(0, ending(true, false, true));
        assertEquals(0, ending(true, true, false));
    }

    private static int sharp(boolean foot, int accidental) {
        byte[] p = new byte[W * H];
        Arrays.fill(p, (byte) 255);
        block(p, 114, 60, 3, 44);
        block(p, 125, 60, 3, 44);
        block(p, 110, 68, 21, 6);
        block(p, 110, 88, 21, 6);
        if (foot) block(p, 119, 110, 3, 9);
        var note = new ScoreNoteEvent(0, .625f, 6, 1, 2, .4f, false, 0, 2, accidental, 0);
        var crop = new ScoreRestEvent(0, .5f, .5f, .18f, 1, 2, .5);
        return PrintedEighthRestRecovery.withoutAttachedFlags(List.of(crop), List.of(note),
                BARS, STAFF, p, p.clone(), W, H).size();
    }

    @Test public void sharpOwnsAnIncompleteCropButNotAnIndependentFoot() {
        assertEquals(0, sharp(false, ScoreNoteEvent.ACCIDENTAL_SHARP));
        assertEquals(1, sharp(true, ScoreNoteEvent.ACCIDENTAL_SHARP));
        assertEquals(1, sharp(false, ScoreNoteEvent.ACCIDENTAL_FROM_KEY));
    }
}
