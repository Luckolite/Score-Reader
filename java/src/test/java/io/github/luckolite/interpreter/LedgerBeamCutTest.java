// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.Arrays;
import org.junit.Test;
import static org.junit.Assert.*;

public class LedgerBeamCutTest {
    private final byte[] plane = new byte[200 * 200];

    private void stripe(int y, int rows, int left, int right) {
        for (int k = y; k < y + rows; k++)
            Arrays.fill(plane, k * 200 + left, k * 200 + right, (byte)45);
    }

    private boolean stem() {
        return RuledStripDividers.ledgerBeam(plane, 200, 200, 100, 80, 20);
    }

    @Test public void ledgerStackRequiresAContinuousShaftAndAttachedBeam() {
        Arrays.fill(plane, (byte)248);
        stripe(38, 122, 99, 102);
        stripe(38, 5, 86, 115);
        stripe(58, 5, 86, 115);
        assertFalse(stem());
        stripe(144, 8, 64, 102);
        assertTrue(stem());
        for (int y = 94; y < 109; y++)
            Arrays.fill(plane, y * 200 + 95, y * 200 + 106, (byte)248);
        assertFalse(stem());
    }

    @Test public void singleThickMarkAndRuleStayIndependent() {
        Arrays.fill(plane, (byte)248);
        stripe(38, 122, 99, 102);
        stripe(38, 24, 86, 115);
        stripe(144, 8, 99, 136);
        assertFalse(stem());
    }
}
