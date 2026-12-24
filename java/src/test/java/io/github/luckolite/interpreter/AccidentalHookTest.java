// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import org.junit.Test;
import java.util.Arrays;
import static org.junit.Assert.*;

public class AccidentalHookTest {
    private final byte[] gray = new byte[144 * 144];

    private void stroke(int y, int rows) {
        for (int j = y; j < y + rows; j++) Arrays.fill(gray, j * 144 + 15, j * 144 + 85, (byte) 0);
    }

    private boolean single() {
        return EnsembleBeamEnds.singleEnd(gray, 144, 144, 72, 115, 20);
    }

    @Test public void staffRuleDoesNotMakeADoubleBeam() {
        Arrays.fill(gray, (byte) 255);
        stroke(48, 10);
        stroke(70, 3);
        assertTrue(single());
        stroke(64, 10);
        assertFalse(single());
    }

    @Test public void rejectsMergedBeamsAndMissingInk() {
        Arrays.fill(gray, (byte) 255);
        assertFalse(single());
        stroke(48, 19);
        assertFalse(single());
        assertFalse(EnsembleBeamEnds.singleEnd(gray, 144, 144, 72, 80, 20));
    }
}
