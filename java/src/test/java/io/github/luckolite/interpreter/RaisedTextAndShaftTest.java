// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.Arrays;
import java.util.List;
import org.junit.Test;
import static org.junit.Assert.*;

public class RaisedTextAndShaftTest {
    private static final int W = 160, H = 130;
    private final byte[] gray = new byte[W * H];

    public RaisedTextAndShaftTest() { Arrays.fill(gray, (byte) 255); }

    private void box(int x, int y, int w, int h) {
        for (int i = y; i < y + h; i++) Arrays.fill(gray, i * W + x, i * W + x + w, (byte) 0);
    }

    private boolean text() {
        return RestShaftEvidence.textBelowStem(gray, W, H, 60, 71, 30, 52, 12);
    }

    @Test public void separatedLettersNeedBothBodiesAndTheStem() {
        box(63, 40, 5, 13);
        box(61, 40, 10, 3);
        assertFalse(text());
        box(47, 40, 10, 13);
        assertFalse(text());
        box(60, 24, 2, 10);
        assertTrue(text());
        box(63, 33, 2, 12);
        assertFalse(text());
    }

    private boolean owned(byte[] source, int staff, float x) {
        var owner = new ScoreNoteEvent(0, x / W, 7, staff, 2, 34f / H, false, 0, 0, 2, 1);
        return RestShaftEvidence.ownsQuarter(gray, source, W, H, 80, 64,
                new SixteenthRestDetector.Staff(40, 96, 14, 1, 2), 0,
                new MeasureRegion(0, 1, 0, 1), List.of(owner));
    }

    @Test public void bareStemNeedsOwnLaneHeadAndUnbrokenInk() {
        for (int y = 40; y <= 96; y += 14) box(0, y - 1, W, 3);
        box(76, 31, 15, 9);
        assertFalse(owned(gray, 1, 84));
        box(76, 34, 2, 49);
        assertTrue(owned(gray, 1, 84));
        assertTrue(owned(gray, 1, 85));
        assertFalse(owned(gray, 1, 86));
        assertFalse(owned(gray, 0, 84));
        assertFalse(owned(gray, 1, 91));
        byte[] clean = gray.clone();
        box(80, 57, 7, 9);
        assertFalse(owned(gray, 1, 84));
        byte[] body = gray.clone();
        System.arraycopy(clean, 0, gray, 0, gray.length);
        assertFalse(owned(body, 1, 84));
    }
}
