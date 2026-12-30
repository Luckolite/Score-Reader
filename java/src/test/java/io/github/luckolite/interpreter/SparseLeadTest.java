// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.Arrays;
import java.util.List;
import org.junit.Test;
import static org.junit.Assert.*;

public class SparseLeadTest {
    private static final int W = 384, H = 200;
    private final byte[] prepared = new byte[W * H];
    private final byte[] source;
    private final OmrMeasurePostProcessor.StaffRun row = new OmrMeasurePostProcessor.StaffRun(
            85, 125, 10, 20, 350, List.of(20, 310), .2f, null);

    public SparseLeadTest() {
        Arrays.fill(prepared, (byte) 255);
        for (int x = 20; x < 350; x++)
            for (int i = 0; i < 5; i++) {
                int y = Math.round(125 + (x - W / 2) * .2f) - 10 * i;
                prepared[y * W + x] = prepared[(y + 1) * W + x] = 0;
            }
        source = prepared.clone();
    }

    private List<float[]> traced(int shift) {
        var track = new StaffPitchTrack(List.of(
                new float[]{242, 135 + shift, 10}, new float[]{292, 145 + shift, 10}));
        return OmrMeasurePostProcessor.sparseLead(row, prepared, source, W, H, 40, 242, track);
    }

    @Test public void followsTheSameMeasuredLinesBeforeTheVerifiedSuffix() {
        var lead = traced(0);
        assertTrue(lead.size() >= 6);
        for (var p : lead) {
            assertTrue(p[0] < 242);
            assertEquals(125 + (p[0] - W / 2) * .2f, p[1], 2f);
        }
    }

    @Test public void refusesWrongPhaseAndMissingSource() {
        assertTrue(traced(10).isEmpty());
        Arrays.fill(source, (byte) 255);
        assertTrue(traced(0).isEmpty());
    }
}
