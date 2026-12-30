// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.Arrays;
import org.junit.Test;
import static org.junit.Assert.*;

public class TerminalPaperEdgeTest {
    private static final int WIDTH = 60, HEIGHT = 160;
    private final byte[] gray = new byte[WIDTH * HEIGHT];
    private final byte[] labels = new byte[gray.length];

    private int edge(int side, int toward) {
        return OmrScoreInterpreter.terminalPaperEdge(gray, labels, WIDTH, HEIGHT, 30, 80,
                80 + 50 * side, side, toward, 12, 170);
    }

    private void clear(int side, int toward, int rows) {
        Arrays.fill(gray, (byte) 25);
        for (int row = 0; row < rows; row++)
            for (int dx = -1; dx <= 3; dx++)
                gray[(80 + (47 - row) * side) * WIDTH + 30 + toward * dx] = (byte) 220;
    }

    @Test public void requiresPaperAcrossShaftAndBeamSide() {
        for (int side : new int[]{-1, 1}) for (int toward : new int[]{-1, 1}) {
            clear(side, toward, 2);
            assertEquals(80 + 45 * side, edge(side, toward));
            assertEquals(80 + 50 * side, edge(side, -toward));
        }
    }

    @Test public void rejectsContinuousShaftAndOneRowSeam() {
        assertEquals(130, edge(1, 1));
        clear(1, 1, 1);
        assertEquals(130, edge(1, 1));
    }

    @Test public void rejectsSemanticConnection() {
        clear(1, 1, 2);
        labels[127 * WIDTH + 32] = 5;
        assertEquals(130, edge(1, 1));
    }

    @Test public void rejectsFaintConnectionAndClippedMargin() {
        clear(1, 1, 2);
        gray[126 * WIDTH + 30] = (byte) 185;
        assertEquals(130, edge(1, 1));
        assertEquals(130, OmrScoreInterpreter.terminalPaperEdge(gray, labels, WIDTH, HEIGHT, 1, 80,
                130, 1, -1, 12, 170));
    }
}
