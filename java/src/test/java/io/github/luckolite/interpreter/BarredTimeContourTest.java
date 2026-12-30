// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import org.junit.Test;
import static org.junit.Assert.*;

public class BarredTimeContourTest {
    private static final int W = 360, H = 200, X = 160, Y = 100, G = 20;

    private static void box(byte[] gray, int l, int t, int r, int b, int value) {
        for (int y = t; y <= b; y++)
            java.util.Arrays.fill(gray, (Y+y)*W+X+l, (Y+y)*W+X+r+1, (byte)value);
    }

    private static byte[] sign(int paper) {
        byte[] gray = new byte[W*H];
        java.util.Arrays.fill(gray, (byte)paper);
        for (int i=-2; i <= 2; i++)box(gray, -140, i*G, 140, i*G+1, 24);
        box(gray, -2, -26, 2, 26, 20);
        box(gray, -18, -14, -10, 14, 20);
        box(gray, -14, -18, 10, -14, 20);
        box(gray, -13, 14, 11, 18, 20);
        box(gray, 1, -14, 14, -3, 20);
        box(gray, 11, 4, 14, 14, 20);
        return gray;
    }

    @Test public void findsBarredBallTerminalOnDarkSource() {
        var result = BarredTimeContour.find(new byte[W*H], sign(245), sign(116), W, H, 180, 235, Y, G);
        assertNotNull(result);
        assertEquals(X, result.x(), 5);
    }

    @Test public void rejectsMissingCutAndSourceDisagreement() {
        byte[] common = sign(255);
        box(common, -2, -28, 2, 28, 255);
        assertFalse(BarredTimeContour.matches(common, W, H, X, Y, G));
        assertNull(BarredTimeContour.find(new byte[W*H], sign(245), common, W, H, 180, 235, Y, G));
    }

    @Test public void rejectsClosedOvalAndDoubleStem() {
        byte[] oval = sign(255);
        box(oval, 3, -13, 10, -4, 255);
        assertFalse(BarredTimeContour.matches(oval, W, H, X, Y, G));
        byte[] sharp = sign(255);
        box(sharp, 5, -28, 9, 28, 20);
        assertFalse(BarredTimeContour.matches(sharp, W, H, X, Y, G));
    }

    @Test public void rejectsHeadAndMissingMargins() {
        byte[] head = sign(255);
        box(head, -17, -12, 15, 12, 12);
        assertFalse(BarredTimeContour.matches(head, W, H, X, Y, G));
        assertFalse(BarredTimeContour.matches(head, W, H, 0, Y, G));
        assertFalse(BarredTimeContour.matches(head, W, H, X, 0, G));
        assertFalse(BarredTimeContour.matches(head, W, H, X, Y, Float.NaN));
    }

    @Test public void refusesTwoDistinctSignsInTheOpeningWindow() {
        byte[] raw = sign(215);
        for (int y = 0; y < H; y++)
            System.arraycopy(raw, y*W+X-28, raw, y*W+X+52, 56);
        assertTrue(BarredTimeContour.matches(raw, W, H, X+80, Y, G));
        assertNull(BarredTimeContour.find(new byte[W*H], raw.clone(), raw, W, H, 190, 266, Y, G));
    }
}
