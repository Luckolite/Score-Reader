// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.Arrays;
import org.junit.Test;
import static org.junit.Assert.*;

public class InlineBassBowlTest {
    private static byte[] ink(boolean secondDot, boolean tail) {
        var gray = new byte[100 * 100];
        Arrays.fill(gray, (byte) 255);
        for (int y = -15; y <= 40; y++) for (int x = -20; x <= 35; x++) {
            double bowl = x*x/256.0 + y*y/144.0;
            if (bowl <= 1 && bowl >= .45
                    || (x+8)*(x+8) + (y-4)*(y-4) < 56
                    || (x-24)*(x-24) + y*y < 18
                    || secondDot && (x-24)*(x-24) + (y-16)*(y-16) < 18
                    || tail && y>9 && Math.abs(x + y - 29) < 6)
                gray[(40 + y) * 100 + 40 + x] = 0;
        }
        return gray;
    }

    @Test public void requiresTailAndBothClefDots() {
        assertTrue(OmrScoreInterpreter.bassBowlInk(ink(true,true), 100, 100, 40, 40, 20));
        assertFalse(OmrScoreInterpreter.bassBowlInk(ink(true,false), 100, 100, 40, 40, 20));
        assertFalse(OmrScoreInterpreter.bassBowlInk(ink(false,true), 100, 100, 40, 40, 20));
        assertFalse(OmrScoreInterpreter.bassBowlInk(ink(false,false), 100, 100, 40, 40, 20));
        assertFalse(OmrScoreInterpreter.bassBowlInk(ink(true,true), 100, 100, 96, 40, 20));
    }
}
