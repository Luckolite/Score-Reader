// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.Arrays;
import java.util.List;
import org.junit.Test;
import static org.junit.Assert.*;

public final class TerminalFlagSlurTest {
    private static final int W = 335, H = 230, GAP = 17, SHAFT = 213;
    private static final int START = 55, END = 252;
    private final byte[] gray = new byte[W * H], labels = new byte[W * H];

    @Test public void readsTheFreeCapBeyondTheOwnedFlag() {
        paint();
        assertTrue(detect(true));
        assertFalse(detect(false));
    }

    @Test public void aShortFlagTailDoesNotReplaceTheFreeCap() {
        paint();
        for (int x = 242; x <= END; x++)
            for (int y = 50; y < 124; y++) {
                gray[y * W + x] = (byte) 255;
                labels[y * W + x] = 0;
            }
        assertFalse(detect(true));
    }

    private void paint() {
        Arrays.fill(gray, (byte) 255);
        for (int y = 124; y <= 192; y += GAP)
            for (int x = 20; x < 320; x++) ink(x, y, 4);
        for (int x = START; x <= END; x++) {
            double u = 2.0 * (x - START) / (END - START) - 1;
            int edge = (int) Math.round(57 + 26 * (1 - Math.sqrt(1 - u * u)));
            int thickness = 1 + (int) Math.round(4 * (1 - u * u));
            for (int y = edge; y < edge + thickness; y++) ink(x, y, 5);
        }
        for (int x = SHAFT; x <= SHAFT + 4; x++)
            for (int y = 57; y <= 121; y++) ink(x, y, 1);
        for (int x = SHAFT + 5; x < SHAFT + 18; x++) {
            int dx = x - SHAFT - 4;
            int top = 61 + dx * dx / 4;
            for (int y = top; y < top + 8; y++) ink(x, y, 5);
        }
    }

    private void ink(int x, int y, int label) {
        gray[y * W + x] = 15;
        labels[y * W + x] = (byte) label;
    }

    private boolean detect(boolean owned) {
        var staff = StaffPitchTrack.fromVerifiedSamples(List.of(
                new float[] {20, 192, GAP}, new float[] {312, 192, GAP}));
        var heads = new PrintedSlurContours.HeadEvidence() {
            public boolean contains(int x, int y) { return false; }
            public boolean closes(PrintedSlurContours.Point cap, int x, int y, boolean first) { return false; }
            public boolean singleStaffFrame() { return true; }
            public boolean ownsInteriorUpstem(int left, int right, float y) {
                return owned && left <= SHAFT && right >= SHAFT;
            }
        };
        return PrintedSlurContours.find(gray, labels, W, H, 35, 45, 285, 165, staff, null, heads).bows().stream()
                .anyMatch(bow -> bow.above() && bow.start().x() <= START + 4 && bow.end().x() >= END - 4);
    }
}
