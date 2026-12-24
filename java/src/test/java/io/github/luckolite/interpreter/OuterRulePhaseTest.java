// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.Arrays;
import org.junit.Test;
import static org.junit.Assert.*;

public class OuterRulePhaseTest {
    private static final int W = 180, H = 170;

    private static byte[] staff() {
        var ink = new byte[W * H];
        Arrays.fill(ink, (byte) 255);
        for (int y = 50; y <= 114; y += 16)
            Arrays.fill(ink, y * W, y * W + W, (byte) 0);
        return ink;
    }

    @Test public void shiftOnlyTowardsTheMissingPrintedRule() {
        var page = staff();
        assertEquals(1, OmrScoreInterpreter.missingOuterRule(page, W, H, 90, 98, 16));
        assertEquals(-1, OmrScoreInterpreter.missingOuterRule(page, W, H, 90, 130, 16));
        assertEquals(0, OmrScoreInterpreter.missingOuterRule(page, W, H, 90, 114, 16));
    }

    @Test public void onlyFiveCompleteLinesCanDisplaceAFrame() {
        var page = staff();
        Arrays.fill(page, 82 * W + 63, 82 * W + 100, (byte) 255);
        assertEquals(0, OmrScoreInterpreter.missingOuterRule(page, W, H, 90, 98, 16));
        page = staff();
        Arrays.fill(page, 34 * W, 35 * W, (byte) 0);
        assertEquals(0, OmrScoreInterpreter.missingOuterRule(page, W, H, 90, 98, 16));
    }

    @Test public void abstainAtClippedFrame() {
        var page = staff();
        assertEquals(0, OmrScoreInterpreter.missingOuterRule(page, W, H, 2, 98, 16));
        assertEquals(0, OmrScoreInterpreter.missingOuterRule(page, W, H, 90, 150, 16));
        assertEquals(0, OmrScoreInterpreter.missingOuterRule(page, W, H, 90, 16, 16));
    }
}
