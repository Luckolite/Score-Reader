// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.Arrays;
import org.junit.Test;
import static org.junit.Assert.*;

public class AdjacentLedgerWingTest {
    private static final int W = 120, H = 100, Y = 50;

    private static int read(int direction, int paper) {
        byte[] ink = new byte[W * H];
        Arrays.fill(ink, (byte) 225);
        for (int y = Y - 1; y <= Y + 1; y++) {
            for (int dx = 0; dx <= 21; dx++)
                if (dx < 10 || dx >= 10 + paper) ink[y * W + 60 + direction * dx] = 30;
        }
        return OmrScoreInterpreter.shortUpperLedgerWing(ink, W, H, 60, direction, Y - 5, Y + 4, 18);
    }

    @Test public void separateStrokeBeyondLedgerDoesNotInvalidateIt() {
        for (int side : new int[] {-1, 1}) assertTrue(Math.abs(Y - read(side, 5)) <= 1);
    }

    @Test public void continuousRuleOrSmallBreakIsNotALedger() {
        for (int side : new int[] {-1, 1}) {
            assertEquals(-1, read(side, 0));
            assertEquals(-1, read(side, 2));
        }
    }
}
