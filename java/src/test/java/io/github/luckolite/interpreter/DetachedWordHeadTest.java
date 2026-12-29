// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.Arrays;
import org.junit.Test;
import static org.junit.Assert.*;

public class DetachedWordHeadTest {
    @Test public void requiresCompleteUnevenLettersAcrossTheStaffMargin() {
        byte[] ink = new byte[160 * 120];
        Arrays.fill(ink, (byte) 255);
        for (int x : new int[]{35, 50, 65, 80, 95}) {
            for (int y = 65; y < 78; y++) Arrays.fill(ink, y * 160 + x, y * 160 + x + 10, (byte) 0);
        }
        assertFalse(OmrScoreInterpreter.detachedWordInk(ink, 160, 120, 68, 70, 48, 16));
        for (int y = 58; y < 65; y++) Arrays.fill(ink, y * 160 + 65, y * 160 + 69, (byte) 0);
        assertTrue(OmrScoreInterpreter.detachedWordInk(ink, 160, 120, 68, 70, 48, 16));
        for (int y = 14; y < 58; y++) ink[y * 160 + 65] = 0;
        assertFalse(OmrScoreInterpreter.detachedWordInk(ink, 160, 120, 68, 70, 48, 16));
    }
}
