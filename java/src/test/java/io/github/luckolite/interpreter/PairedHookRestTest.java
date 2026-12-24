// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.Arrays;
import org.junit.Test;
import static org.junit.Assert.*;

public class PairedHookRestTest {
    private static byte[] sample(int depth) {
        byte[] data = new byte[140*160];
        Arrays.fill(data,(byte)255);
        Arrays.fill(data,70*140,71*140,(byte)0);
        for (int y = 0; y < depth; y++) {
            Arrays.fill(data,(58+y)*140+58,(58+y)*140+74,(byte)0);
            Arrays.fill(data,(78+y)*140+60,(78+y)*140+76,(byte)0);
        }
        return data;
    }

    @Test public void requiresBothHooks() {
        byte[] g = sample(6);
        assertTrue(OutsideQuarterRest.pairedHooks(g,140,160,70,60,20));
        Arrays.fill(g,75*140,90*140,(byte)255);
        assertFalse(OutsideQuarterRest.pairedHooks(g,140,160,70,60,20));
    }

    @Test public void rejectsFullHeadsAndClipping() {
        byte[] g = sample(13);
        assertFalse(OutsideQuarterRest.pairedHooks(g,140,160,70,60,20));
        assertFalse(OutsideQuarterRest.pairedHooks(g,140,160,30,60,20));
    }
}
