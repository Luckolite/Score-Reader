// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.Arrays;
import org.junit.Test;
import static org.junit.Assert.*;

public class RepeatedSharpHeaderTest {
    @Test public void thirdSharpNeedsPrintedOrderAndIndependentClef() {
        byte[] ink = new byte[300*180], mask = new byte[ink.length];
        Arrays.fill(ink, (byte) 255);
        sharp(ink, mask, 136, 60);
        sharp(ink, mask, 158, 84);
        assertTrue(read(ink, mask) < 0);
        sharp(ink, mask, 180, 52);
        assertTrue(read(ink, mask) < 0);
        for (int y = 45; y < 135; y++)
            Arrays.fill(mask, 300*y+83, 300*y+99, OmrMeasurePostProcessor.CLEF_OR_KEY);
        assertEquals(180, read(ink, mask), 5);
        for (int y = 62; y < 99; y++) Arrays.fill(ink, y*300+188, y*300+206, (byte) 0);
        assertTrue(read(ink, mask) < 0);
    }
    private static int read(byte[] ink, byte[] mask) {
        return PairedSharpHeader.ensembleThird(mask, ink, 300, 180, 235, 60, 16, true);
    }
    private static void sharp(byte[] g, byte[] labels, int x, int y) {
        for (int j = -20; j <= 20; j++) for (int i = -8; i <= 8; i++)
            if (Math.abs(i)==4 || Math.abs(Math.abs(j)-6) <= 2) {
                int at = (y+j)*300+x+i;
                g[at] = 0;
                labels[at] = OmrMeasurePostProcessor.CLEF_OR_KEY;
            }
    }
}
