// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.Arrays;
import org.junit.Test;
import static org.junit.Assert.*;

public class OpeningHeaderInkTest {
    private static final int W = 520, H = 380;
    private final byte[] ink = new byte[W * H];
    private final int top = 110, left = 220;
    private int gap;

    private void stroke(double x0, double y0, double x1, double y1) {
        for (int y = top + (int) Math.round(y0 * gap); y < top + Math.round(y1 * gap); y++)
            Arrays.fill(ink, y * W + left + (int) Math.round(x0 * gap),
                    y * W + left + (int) Math.round(x1 * gap), (byte) 0);
    }

    private void numeral(int row) {
        stroke(.25, row, .54, row + 1.48);
        stroke(.23, row + 1.28, 1.77, row + 1.52);
        stroke(1.16, row + .26, 1.51, row + 2);
    }

    private void page(int spacing) {
        gap = spacing;
        Arrays.fill(ink, (byte) 255);
        for (int i = 0; i < 5; i++) stroke(-5, i - .04, 4, i + .04);
        stroke(-2, -1.2, -1.53, 5.4);
        stroke(-3.22, 1.52, -.61, 2.22);
        stroke(-3.22, 2.16, -2.86, 3.36);
        stroke(-3.22, 3.18, -.61, 3.57);
        stroke(-1.09, 2.16, -.61, 3.36);
        numeral(0);
    }

    private boolean owns(double x, double y) {
        int i = left + (int) Math.round(gap * x), j = top + (int) Math.round(gap * y);
        return OpeningHeaderInk.owns(ink, W, H, top, gap, left, i, i + gap / 3,
                j, j + gap / 3, gap * gap / 10);
    }

    @Test public void bothGlyphsOwnTheirFragmentsAcrossScales() {
        for (int spacing : new int[]{12,16,21,25,29,32}) {
            page(spacing);
            numeral(2);
            assertTrue("clef " + gap, owns(-2, 1.74));
            assertTrue("meter " + gap, owns(1.16, 3.12));
            assertFalse(owns(2.15, 2));
        }
    }

    @Test public void protectsSingleNumeralAndAttachedStems() {
        page(24);
        assertFalse(owns(-2, 1.74));
        numeral(2);
        stroke(1.35, -1, 1.49, 2);
        assertFalse(owns(1.16, 3.12));
        assertFalse(owns(-2, 1.74));
    }

    @Test public void repeatedChordHeadsDoNotEstablishAnOpening() {
        page(24);
        for (int row : new int[]{0,2}) {
            stroke(.23, row + .55, 1.55, row + 1.45);
            stroke(1.5, row, 1.6, row + 2);
        }
        assertFalse(owns(1.15, 2.65));
        page(24);
        numeral(2);
        assertFalse(OpeningHeaderInk.owns(ink, W, H, top, gap, left, 248, 272, 178, 196, 360));
    }
}
