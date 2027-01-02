// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.Arrays;
import org.junit.Test;
import static org.junit.Assert.*;

public class CompactOpenHeadTest {
    @Test public void openPocketsNeedAContinuousRuleAndCompactOutline() {
        byte[] g = new byte[100*100];
        Arrays.fill(g, (byte) 255);
        for (int j = -12; j <= 12; j++) for (int i = -14; i <= 14; i++) {
            double d = (i + .38*j)*(i + .38*j)/100 + j*j/121.0;
            if (d <= 1 && d >= .36) g[(50+j)*100+50+i] = 0;
        }
        assertFalse(StackedHeadSplitting.compactOpenHead(g, 100, 100, 50, 50, 21, 23, 15));
        Arrays.fill(g, 5000, 5100, (byte) 0);
        assertTrue(StackedHeadSplitting.compactOpenHead(g, 100, 100, 50, 50, 21, 23, 15));
        assertFalse(StackedHeadSplitting.compactOpenHead(g, 100, 100, 50, 50, 21, 31, 15));
        for (int y = 41; y <= 60; y++) Arrays.fill(g, y*100+42, y*100+59, (byte) 0);
        assertFalse(StackedHeadSplitting.compactOpenHead(g, 100, 100, 50, 50, 21, 23, 15));
    }
}
