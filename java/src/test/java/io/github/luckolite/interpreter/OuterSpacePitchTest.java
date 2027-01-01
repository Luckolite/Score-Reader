// Copyright 2027 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.Arrays;
import org.junit.Test;
import static org.junit.Assert.*;

public final class OuterSpacePitchTest {
    private static final int W = 360, H = 320, X = 180, BOTTOM = 200, GAP = 16;
    private final byte[] labels = new byte[W * H];

    private byte[] rules(int count) {
        byte[] ink = new byte[W * H];
        Arrays.fill(ink, (byte) 242);
        for (int i = 0; i < count; i++) {
            int start = (BOTTOM - GAP * i) * W;
            Arrays.fill(ink, start + 12, start + W - 12, (byte) 60);
            Arrays.fill(labels, start + 12, start + W - 12, (byte) 4);
        }
        return ink;
    }

    private float[] fit(byte[] prepared, byte[] source, int y, float floor, float gap) {
        return StaffLocalRules.confirmedOuterSpace(labels, prepared, source, W, H,
                X, y, X - 10, X + 10, floor, gap);
    }

    @Test public void spacingErrorAtOuterLineNeedsFiveRulesOnBothPlanes() {
        byte[] paper = rules(5);
        int y = BOTTOM - 4 * GAP - GAP / 2;
        assertEquals(8, Math.round(2f * (BOTTOM - 1 - y) / 17));
        float[] result = fit(paper, paper.clone(), y, BOTTOM - 1, 17);
        assertNotNull(result);
        assertEquals(9, Math.round(2 * (result[0] - y) / result[1]));
        assertNull(fit(paper, paper.clone(), y, BOTTOM, GAP));
        assertNull(fit(paper, paper, y, BOTTOM - 1, 17));
        assertNull(fit(paper, rules(4), y, BOTTOM - 1, 17));
        assertNull(fit(paper, paper.clone(), y + GAP / 2, BOTTOM - 1, 17));
    }

    @Test public void mirroredBottomRuleRequiresCenteredSpace() {
        byte[] paper = rules(5);
        int y = BOTTOM + GAP / 2;
        float[] result = fit(paper, paper.clone(), y, BOTTOM + 5, GAP);
        assertNotNull(result);
        assertEquals(-1, Math.round(2 * (result[0] - y) / result[1]));
        assertNull(fit(paper, paper.clone(), BOTTOM + 3, BOTTOM, GAP));
    }
}
