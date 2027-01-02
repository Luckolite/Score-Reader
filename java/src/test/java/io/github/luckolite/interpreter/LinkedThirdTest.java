// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.Arrays;
import org.junit.Test;
import static org.junit.Assert.*;

public class LinkedThirdTest {
    private final byte[] ink = new byte[60*60], raw = new byte[60*60];

    public LinkedThirdTest() {
        Arrays.fill(ink, (byte)217);
        Arrays.fill(raw, (byte)183);
        mark(14, 10, 16, 6);
    }

    private void mark(int x, int y, int w, int h) {
        for (int j=y; j<y+h; j++)
            for (int i=x; i<x+w; i++) ink[j*60+i]=raw[j*60+i]=38;
    }

    private boolean rail(boolean hook) {
        return WrittenAccidentalSelection.doubleRailTip(ink,raw,60,60,30,10,-1,10,hook);
    }

    @Test public void tipNeedsBothBandsAndAnOpenSeam() {
        assertFalse(rail(false));
        mark(14,18,16,6);
        assertTrue(rail(false));
        assertFalse(rail(true));
        Arrays.fill(raw,16*60,18*60,(byte)53);
        assertFalse(rail(false));
    }

    @Test public void hookNeedsAnExtendedPrimaryAndShortSecondary() {
        mark(23,18,7,6);
        assertTrue(rail(true));
        assertFalse(rail(false));
        Arrays.fill(ink,10*60,16*60,(byte)213);
        assertFalse(rail(true));
    }
}
