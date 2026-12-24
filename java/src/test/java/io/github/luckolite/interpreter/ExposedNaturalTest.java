// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.Arrays;
import org.junit.Test;
import static org.junit.Assert.*;

public class ExposedNaturalTest {
    @Test public void brokenCenterRequiresBothOpposingTails() {
        byte[] g = new byte[140*120];
        Arrays.fill(g, (byte) 255);
        for (int y = 27; y < 52; y++) g[140*y+60] = 0;
        for (int y : new int[]{49,68})
            for (int j = 0; j < 5; j++) Arrays.fill(g, 140*(y+j)+60, 140*(y+j)+72, (byte) 0);
        assertFalse(NaturalCancellation.exposedNatural(g, 140, 120, 100, 60, 20));
        for (int y = 72; y <= 93; y++) g[140*y+71] = 0;
        assertTrue(NaturalCancellation.exposedNatural(g, 140, 120, 100, 60, 20));
        for (int y = 26; y <= 93; y++) g[140*y+60] = g[140*y+71] = 0;
        assertFalse(NaturalCancellation.exposedNatural(g, 140, 120, 100, 60, 20));
    }

    @Test public void staffRulesAloneCannotProveACancellation() {
        byte[] g = new byte[140*120];
        Arrays.fill(g, (byte) 255);
        for (int y = 20; y <= 100; y += 20) Arrays.fill(g, 140*y, 140*(y+3), (byte) 0);
        assertFalse(NaturalCancellation.exposedNatural(g, 140, 120, 100, 60, 20));
        assertFalse(NaturalCancellation.exposedNatural(g, 140, 120, 12, 20, 20));
    }
}
