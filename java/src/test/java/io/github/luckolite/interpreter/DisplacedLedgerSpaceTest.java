// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import static org.junit.Assert.*;
import java.util.Arrays;
import org.junit.Test;

public final class DisplacedLedgerSpaceTest {
    private static byte[] ruled(int y) {
        byte[] a = new byte[100 * 100];
        Arrays.fill(a, (byte) 245);
        for (int r = y - 1; r <= y + 1; r++) Arrays.fill(a, r * 100 + 30, r * 100 + 71, (byte) 24);
        return a;
    }

    @Test public void bothPlanesMustShowTheLedgerBelowTheHead() {
        var space = ruled(50);
        var line = ruled(40);
        assertTrue(OmrScoreInterpreter.displacedLedgerSpace(space, space.clone(), 100, 100, 50, 40, 20));
        assertFalse(OmrScoreInterpreter.displacedLedgerSpace(space, line, 100, 100, 50, 40, 20));
        assertFalse(OmrScoreInterpreter.displacedLedgerSpace(line, line.clone(), 100, 100, 50, 40, 20));
        for (int i = 0; i < space.length; i++) if (line[i] == 24) space[i] = 24;
        assertFalse(OmrScoreInterpreter.displacedLedgerSpace(space, space.clone(), 100, 100, 50, 40, 20));
    }
}
