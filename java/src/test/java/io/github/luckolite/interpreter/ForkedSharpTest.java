// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.Arrays;
import org.junit.Test;
import static org.junit.Assert.*;

public class ForkedSharpTest {
    private final byte[] labels = new byte[120*120];
    private final byte[] ink = new byte[120*120];

    private void stroke(int x, int y, int w, int h) {
        for (int i = y; i < y+h; i++) {
            Arrays.fill(labels,i*120+x,i*120+x+w,OmrMeasurePostProcessor.CLEF_OR_KEY);
            Arrays.fill(ink,i*120+x,i*120+x+w,(byte)0);
        }
    }

    public ForkedSharpTest() {
        Arrays.fill(ink,(byte)255);
        stroke(38,50,22,4);
        stroke(38,67,22,4);
        stroke(42,33,4,40);
        stroke(52,49,4,39);
    }

    @Test public void requireTwoFullSpines() {
        assertFalse(EnsembleSharpInk.forkedSharp(labels,ink,120,120,80,60,20));
        stroke(42,73,4,14);
        stroke(52,33,4,16);
        assertTrue(EnsembleSharpInk.forkedSharp(labels,ink,120,120,80,60,20));
    }

    @Test public void requireIndependentLabelSupport() {
        stroke(42,73,4,14);
        stroke(52,33,4,16);
        Arrays.fill(labels,(byte)0);
        assertFalse(EnsembleSharpInk.forkedSharp(labels,ink,120,120,80,60,20));
    }
}
