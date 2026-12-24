// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.Arrays;
import org.junit.Test;
import static org.junit.Assert.*;

public class FlatBarlineOwnershipTest {
    @Test public void barNeedsFlatInkWithoutSemanticHead() {
        byte[] g = new byte[160*150], labels = new byte[g.length];
        Arrays.fill(g, (byte) 255);
        for (int y = 50; y <= 90; y++) Arrays.fill(g,160*y+60,160*y+63,(byte)0);
        assertFalse(EnsembleSharpInk.flatFragment(labels,g,160,150,65,82,16));
        for (int j = -9; j <= 9; j++)
            for (int i = -2; i <= 11; i++) {
                double r = i*i/121.0 + j*j/81.0;
                if (r >= .4 && r <= 1) g[(78+j)*160+63+i] = 0;
            }
        assertTrue(EnsembleSharpInk.flatFragment(labels,g,160,150,65,82,16));
        for (int y = 72; y <= 84; y++)
            Arrays.fill(labels,160*y+60,160*y+73, OmrMeasurePostProcessor.NOTEHEAD);
        assertFalse(EnsembleSharpInk.flatFragment(labels,g,160,150,65,82,16));
    }
}
