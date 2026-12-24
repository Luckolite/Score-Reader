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

    @Test public void clippedPrefixCanUseAnAdjacentClefButCannotCrossAnAttack() {
        assertFalse(HeaderMeterBoundary.headerOnly(labels, W, H, 28, 70, 10, 290));
        assertTrue(HeaderMeterBoundary.clippedHeader(labels, W, H, 28, 70, 10, 290));
        labels[W * 55 + 24] = OmrMeasurePostProcessor.NOTEHEAD;
        assertFalse(HeaderMeterBoundary.clippedHeader(labels, W, H, 28, 70, 10, 290));
    }

    @Test public void distantClefCannotJustifyDiscardingTheOpening() {
        assertFalse(HeaderMeterBoundary.clippedHeader(labels, W, H, 46, 70, 10, 290));
    }

    @Test public void systemBracketNeedsEmptyMarginAndClefInk() {
        int w = 240, h = 300;
        byte[] mask = new byte[w*h], gray = new byte[w*h];
        Arrays.fill(gray, (byte)255);
        for (int y = 20; y < 280; y++) {
            for (int x = 78; x < 81; x++) {
                mask[y*w+x] = OmrMeasurePostProcessor.STEM_OR_REST;
                gray[y*w+x] = 0;
            }
        }
        assertFalse(HeaderMeterBoundary.printedStart(mask, gray, w, h, 20, 104, 10, 290));
        for (int y = 35; y < 265; y++)
            Arrays.fill(mask, y*w+99, y*w+109, OmrMeasurePostProcessor.CLEF_OR_KEY);
        assertTrue(HeaderMeterBoundary.printedStart(mask, gray, w, h, 20, 104, 10, 290));
        mask[w*90+40] = OmrMeasurePostProcessor.NOTEHEAD;
        assertFalse(HeaderMeterBoundary.printedStart(mask, gray, w, h, 20, 104, 10, 290));
    }
}
