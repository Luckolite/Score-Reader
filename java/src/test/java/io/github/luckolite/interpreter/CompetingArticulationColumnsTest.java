// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.Arrays;
import java.util.List;
import org.junit.Test;
import static org.junit.Assert.assertArrayEquals;

public class CompetingArticulationColumnsTest {
    private static final int WIDTH = 1100;
    private static final int HEIGHT = 1250;
    private static final int X = 260;
    private static final int Y = 190;

    @Test
    public void centeredInkDoesNotChooseBetweenSeparateAttacks() {
        for (int gap : new int[]{12, 16, 20}) {
            for (int side : new int[]{-1, 1}) {
                for (int mark : new int[]{NoteArticulation.ACCENT, NoteArticulation.TENUTO}) {
                    if (mark == NoteArticulation.ACCENT && gap == 16) continue;
                    for (int offset : new int[]{-1, 0, 1}) {
                        byte[] ink = mark(mark, gap, side, offset);
                        int half = Math.round(.54f * gap);
                        var left = anchor(X - half, Y, gap);
                        var right = anchor(X + half, Y, gap);
                        assertArrayEquals(new int[]{0, 0}, detect(ink, left, right));
                        assertArrayEquals(new int[]{0, 0}, detect(ink, right, left));
                    }
                }
            }
        }
    }

    @Test
    public void alignedAttackAndSharedChordKeepTheirMarks() {
        for (int gap : new int[]{12, 16, 20}) {
            for (int side : new int[]{-1, 1}) {
                for (int mark : new int[]{NoteArticulation.ACCENT, NoteArticulation.TENUTO}) {
                    if (mark == NoteArticulation.ACCENT && gap == 16) continue;
                    byte[] ink = mark(mark, gap, side, 0);
                    var centered = anchor(X, Y, gap);
                    var neighbor = anchor(X + Math.round(.59f * gap), Y + side * gap / 3, gap);
                    assertArrayEquals("gap="+gap+" side="+side+" mark="+mark, new int[]{mark}, detect(ink, centered));
                    assertArrayEquals(new int[]{mark, 0}, detect(ink, centered, neighbor));
                    assertArrayEquals(new int[]{0, mark}, detect(ink, neighbor, centered));
                    assertArrayEquals(new int[]{mark, mark}, detect(ink, centered, anchor(X, Y + gap, gap)));
                }
            }
        }
    }

    @Test
    public void marcatoUsesTheSameAmbiguityRule() {
        byte[] ink = mark(NoteArticulation.MARCATO, 12, -1, 0);
        assertArrayEquals(new int[]{NoteArticulation.MARCATO}, detect(ink, anchor(X, Y, 12)));
        assertArrayEquals(new int[]{0, 0}, detect(ink, anchor(X - 6, Y, 12), anchor(X + 6, Y, 12)));
        assertArrayEquals(new int[]{0, 0}, detect(ink, anchor(X + 6, Y, 12), anchor(X - 6, Y, 12)));
    }

    private static NoteArticulationDetector.Anchor anchor(int x, int y, int gap) {
        return new NoteArticulationDetector.Anchor(x, y, gap, 0);
    }

    private static int[] detect(byte[] ink, NoteArticulationDetector.Anchor... anchors) {
        return NoteArticulationDetector.detect(new byte[ink.length], ink, WIDTH, HEIGHT, List.of(anchors));
    }

    private static byte[] mark(int kind, int gap, int side, int offset) {
        byte[] ink = new byte[WIDTH * HEIGHT];
        Arrays.fill(ink, (byte) 255);
        int x = X + offset, y = Y + side * gap * 2;
        switch (kind) {
            case NoteArticulation.ACCENT -> {
                int half = gap * 2 / 3;
                draw(ink, x - half, y - gap / 2, x + half, y);
                draw(ink, x + half, y, x - half, y + gap / 2);
            }
            case NoteArticulation.TENUTO -> draw(ink, x - gap / 2, y, x + gap / 2, y);
            case NoteArticulation.MARCATO -> {
                draw(ink, x - gap / 2, y + gap / 2, x, y - gap / 2);
                draw(ink, x, y - gap / 2, x + gap / 2, y + gap / 2);
            }
            default -> throw new AssertionError(kind);
        }
        return ink;
    }

    private static void draw(byte[] ink, int left, int top, int right, int bottom) {
        int steps = Math.max(Math.abs(right - left), Math.abs(bottom - top));
        for (int i = 0; i <= steps; i++) {
            int x = left + Math.round((right - left) * i / (float) steps);
            int y = top + Math.round((bottom - top) * i / (float) steps);
            ink[y * WIDTH + x] = 0;
        }
    }
}
