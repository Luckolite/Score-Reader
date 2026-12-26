// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import static org.junit.Assert.*;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import org.junit.Test;

public final class UnsupportedBarReviewTest {
    private static final int W = 600, H = 150;

    private static ScorePageInterpretation bars(int... edges) {
        var bars = new ArrayList<MeasureRegion>();
        for (int i = 1; i < edges.length; i++)
            bars.add(new MeasureRegion((float) edges[i - 1] / W, (float) edges[i] / W, .08f, .92f));
        return new ScorePageInterpretation(bars, List.of());
    }

    private static StaffGeometryReview.Pair frame() {
        byte[] ink = new byte[W * H];
        Arrays.fill(ink, (byte) 251);
        for (int y = 24; y <= 128; y++) ink[y * W + 200] = ink[y * W + 380] = 70;
        return new StaffGeometryReview.Pair(48f / H, 128f / H, 6f / H, 6f / W, 50, W, ink);
    }

    @Test public void alignedStemsCannotOutvoteAnIndependentBar() {
        var a = bars(20, 201, 300, 379, 560);
        var b = bars(20, 200, 380, 560);
        var preview = frame();
        var detail = frame();
        for (int offset : new int[]{24, 104}) {
            for (int y = offset; y < offset + 17; y++) {
                preview.source()[y * W + 300] = 80;
                detail.source()[y * W + 300] = 80;
            }
        }
        assertTrue(StaffGeometryReview.unsupportedCut(a, b, preview, detail));
        assertFalse(StaffGeometryReview.unsupportedCut(bars(20, 170, 300, 380, 560), b, preview, detail));
        assertFalse(StaffGeometryReview.unsupportedCut(bars(20, 200, 300, 350, 380, 560), b, preview, detail));
        for (int y = 24; y <= 48; y++) detail.source()[y * W + 300] = 80;
        assertFalse(StaffGeometryReview.unsupportedCut(a, b, preview, detail));
        for (int y = 48; y <= 104; y++) preview.source()[y * W + 300] = 80;
        assertFalse(StaffGeometryReview.unsupportedCut(a, b, preview, frame()));
        assertFalse(StaffGeometryReview.unsupportedCut(a, b, frame(), preview));
    }
}
