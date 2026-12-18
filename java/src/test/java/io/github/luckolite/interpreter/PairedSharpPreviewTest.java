// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.Arrays;
import org.junit.Test;
import static org.junit.Assert.*;

public class PairedSharpPreviewTest {
    private static final int W = 280, H = 455;
    private final byte[] ink = new byte[W * H], labels = new byte[W * H];

    private void mark(int left, int top, int width, int height, byte role) {
        for (int y = top; y < top + height; y++) {
            Arrays.fill(labels, y * W + left, y * W + left + width, role);
            Arrays.fill(ink, y * W + left, y * W + left + width, role == 0 ? (byte) 255 : 0);
        }
    }

    private boolean preview() {
        return PairedSharpPreview.matches(labels, ink, W, H, 74, 217,
                new int[]{70, 290}, new int[]{150, 370}, new float[]{20, 20});
    }

    public PairedSharpPreviewTest() {
        Arrays.fill(ink, (byte) 255);
        mark(70, 70, 10, 301, OmrMeasurePostProcessor.SYMBOL);
        for (int y : new int[]{70, 290}) {
            mark(174, y + 3, 15, 32, OmrMeasurePostProcessor.SYMBOL);
            mark(174, y + 45, 15, 32, OmrMeasurePostProcessor.SYMBOL);
        }
        for (int[] centers : new int[][]{{70, 100, 60, 90, 120}, {310, 340, 300, 330, 290}})
            for (int i = 0; i < centers.length; i++) {
                int x = 94 + i * 15;
                for (int dy : new int[]{-10, 4})
                    mark(x - 6, centers[i] + dy, 13, 7, OmrMeasurePostProcessor.CLEF_OR_KEY);
                mark(x - 2, centers[i] - 15, 4, 30, OmrMeasurePostProcessor.CLEF_OR_KEY);
            }
        mark(151, 285, 7, 7, OmrMeasurePostProcessor.NOTEHEAD);
    }

    @Test public void recognizesBothRowsDespiteLocalHeadAlias() {
        assertTrue(preview());
    }

    @Test public void preservesTrailingAttack() {
        mark(201, 316, 14, 12, OmrMeasurePostProcessor.NOTEHEAD);
        assertFalse(preview());
    }

    @Test public void preservesStemOnTopOfSignature() {
        mark(182, 74, 3, 64, OmrMeasurePostProcessor.STEM_OR_REST);
        assertFalse(preview());
    }

    @Test public void requiresEntireSharpSequence() {
        mark(116, 283, 15, 35, (byte) 0);
        assertFalse(preview());
    }

    @Test public void requiresBothMeterDigits() {
        mark(174, 335, 15, 32, (byte) 0);
        assertFalse(preview());
    }

    @Test public void rejectsFusedDigits() {
        mark(174, 104, 15, 12, OmrMeasurePostProcessor.SYMBOL);
        assertFalse(preview());
    }

    @Test public void requiresClosingRule() {
        mark(70, 70, 8, 301, (byte) 0);
        assertFalse(preview());
    }
}
