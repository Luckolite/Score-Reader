// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;

import java.util.Arrays;
import java.util.List;
import org.junit.Test;

public class PrintedOpeningBulbTest {
    private static final int W = 500, H = 200;
    private static final List<MeasureRegion> BARS = List.of(
            new MeasureRegion(.05f, .55f, .1f, .9f), new MeasureRegion(.55f, 1, .1f, .9f));
    private static final ScoreRestEvent REPEAT = new ScoreRestEvent(1, .1f, .5f, .17f, 0, 2, .5);

    private static ScoreNoteEvent note(float position, int stem) {
        return new ScoreNoteEvent(0, position, 5, 0, 2, .445f, false, 0, 1,
                0, 0, 1, 0, 0, 30, false, 0, false,
                0, 0, 1, stem, ScoreNoteEvent.Kind.PITCHED, ScoreNoteEvent.VisualSize.FULL);
    }

    private static byte[] ink(boolean tail) {
        byte[] image = new byte[W * H];
        Arrays.fill(image, (byte) 255);
        for (int y = 87; y <= 95; y++) {
            Arrays.fill(image, y * W + 44, y * W + 55, (byte) 0);
            Arrays.fill(image, y * W + 61, y * W + 66, (byte) 0);
        }
        if (tail) for (int y = 96; y < 117; y++) {
            int mid = 57 + Math.round(4.4f - .35f * (y - 100));
            Arrays.fill(image, y * W + mid - 1, y * W + mid + 2, (byte) 0);
        }
        return image;
    }

    private static ScoreRestEvent recover(byte[] raw, int stem, ScoreRestEvent... rests) {
        var head = note(.1f, stem);
        return PrintedEighthRestRecovery.openingBulb(ink(true), raw, W, H, BARS,
                List.of(head, note(.36f, 0)), List.of(rests),
                new SixteenthRestDetector.Staff(60, 140, 20, 0, 2), head, 50);
    }

    @Test public void requiresMatchingPositionAndIndependentTailInk() {
        assertEquals(.5, recover(ink(true), 0, REPEAT).durationBeats(), 0);
        assertNull(recover(ink(false), 0, REPEAT));
        assertNull(recover(ink(true), 0));
        assertNull(recover(ink(true), 1, REPEAT));
        assertNull(recover(ink(true), 0, REPEAT, new ScoreRestEvent(0, .12f, .5f, .17f, 0, 2, .5)));
    }
}
