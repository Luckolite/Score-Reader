// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.Arrays;
import org.junit.Test;
import static org.junit.Assert.*;

public class HangingChordInkTest {
    private final byte[] ink = new byte[360 * 220];
    private void stroke(int x, int y, int w, int h) {
        for (int j = y; j < y + h; j++) Arrays.fill(ink, j * 360 + x, j * 360 + x + w, (byte)0);
    }

    public HangingChordInkTest() {
        Arrays.fill(ink, (byte)250);
        stroke(82, 135, 2, 50);
        stroke(68, 150, 30, 5);
    }

    private int terminal() {
        return HangingChordInk.terminal(ink, 360, 220, 80, 132, 16);
    }

    @Test public void requiresBothDashesAndTerminalBody() {
        stroke(68, 166, 30, 5);
        assertEquals(-1, terminal());
        stroke(82, 181, 15, 11);
        assertEquals(186, terminal());
        assertEquals(-1, HangingChordInk.terminal(ink, 360, 220, 80, 188, 16));
    }

    @Test public void rejectsMissingOrExtraDashAndDisconnectedStem() {
        stroke(82, 181, 15, 11);
        assertEquals(-1, terminal());
        stroke(68, 166, 30, 5);
        stroke(68, 194, 30, 5);
        assertEquals(-1, terminal());
        Arrays.fill(ink, 194 * 360, 200 * 360, (byte)255);
        Arrays.fill(ink, 155 * 360, 166 * 360, (byte)255);
        assertEquals(-1, terminal());
    }
}
