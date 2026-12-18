// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.Arrays;
import org.junit.Test;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public final class UpperDyadLinkTest {
    private static final int WIDTH = 230, HEIGHT = 220, GAP = 16;
    private final byte[] gray = new byte[WIDTH * HEIGHT];

    @Test public void removingDottedValuesRequiresAnUnbrokenUpperBeam() throws Exception {
        Arrays.fill(gray, (byte) 255);
        for (int x : new int[]{66, 122}) {
            for (int y : new int[]{108, 132}) fill(x - 8, x + 9, y - 5, y + 5, 0);
            fill(x + 8, x + 10, 59, 132, 0);
        }
        fill(75, 131, 59, 64, 0);
        fill(75, 131, 71, 76, 0);
        assertTrue(connected());
        fill(99, 108, 56, 80, 255);
        assertFalse(connected());
    }

    private boolean connected() throws Exception {
        var link = ClosedSixteenthDyads.class.getDeclaredMethod("unbrokenUpperDyadLink",
                ClosedSixteenthDyads.Ink.class, ClosedSixteenthDyads.Dyad.class,
                ClosedSixteenthDyads.Dyad.class, float.class);
        link.setAccessible(true);
        return (boolean) link.invoke(null, new ClosedSixteenthDyads.Ink(gray, WIDTH, HEIGHT),
                pair(66, 0), pair(122, 2), (float) GAP);
    }

    private static ClosedSixteenthDyads.Dyad pair(int x, int index) {
        return new ClosedSixteenthDyads.Dyad(head(index, x, 108, 4), head(index + 1, x, 132, 1));
    }

    private static ClosedSixteenthDyads.Head head(int index, int x, int y, int step) {
        var note = new ScoreNoteEvent(0, x / (float) WIDTH, step, 0, 1,
                y / (float) HEIGHT, false, index < 2 ? 1 : 0, 2, 2, 0).withStemDirection(1);
        return new ClosedSixteenthDyads.Head(index, note, x, y);
    }

    private void fill(int left, int right, int top, int bottom, int tone) {
        for (int y = top; y <= bottom; y++)
            Arrays.fill(gray, y * WIDTH + left, y * WIDTH + right + 1, (byte) tone);
    }
}
