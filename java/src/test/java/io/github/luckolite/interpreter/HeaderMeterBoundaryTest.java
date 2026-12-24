// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import static org.junit.Assert.*;
import java.util.Arrays;
import org.junit.Test;

public class HeaderMeterBoundaryTest {
    private static final int W = 100, H = 300;
    private final byte[] labels = new byte[W * H];

    public HeaderMeterBoundaryTest() {
        for (int top : new int[] {30, 170}) {
            for (int y = top; y < top + 60; y++) {
                Arrays.fill(labels, y * W + 10, y * W + 16, OmrMeasurePostProcessor.CLEF_OR_KEY);
                Arrays.fill(labels, y * W + 60, y * W + 68, OmrMeasurePostProcessor.SYMBOL);
            }
        }
    }

    private boolean header() {
        return HeaderMeterBoundary.headerOnly(labels, W, H, 4, 70, 10, 290);
    }

    @Test public void digitFragmentCannotHideAnEarlierAttack() {
        Arrays.fill(labels, W * 55 + 60, W * 55 + 66, OmrMeasurePostProcessor.NOTEHEAD);
        assertTrue(header());
        labels[W * 62 + 31] = OmrMeasurePostProcessor.NOTEHEAD;
        assertFalse(header());
    }

    @Test public void preservesGenuineBarOrStem() {
        assertTrue(header());
        for (int y = 40; y < 90; y++) labels[y * W + 55] = OmrMeasurePostProcessor.STEM_OR_REST;
        assertFalse(header());
    }

    @Test public void rejectsFullHeadEvenInsideSignatureColumn() {
        for (int y = 55; y < 65; y++)
            Arrays.fill(labels, y * W + 57, y * W + 69, OmrMeasurePostProcessor.NOTEHEAD);
        assertFalse(header());
    }

    @Test public void requiresHeaderInkAsWellAsSymbols() {
        for (int i = 0; i < labels.length; i++) if (labels[i] == OmrMeasurePostProcessor.CLEF_OR_KEY) labels[i] = 0;
        assertFalse(header());
    }
}
