// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.Arrays;
import org.junit.Test;
import static org.junit.Assert.*;

public final class ContactConsensusTest {
    private static final int W = 416, H = 120;
    private final byte[] labels = new byte[W * H], ink = new byte[W * H];

    private void row(int examples, int missing) {
        Arrays.fill(ink, (byte) 246);
        for (int i = 0; i < examples + missing; i++) {
            int center = H / 2 * W + 28 + 36 * i;
            for (int y = -8; y <= 8; y++) {
                for (int x = -11; x <= 11; x++) {
                    if ((x + .5 * y) * (x + .5 * y) + 1.8 * y * y > 100) continue;
                    ink[center + y * W + x] = 18;
                    if (i < examples) labels[center + y * W + x] = OmrMeasurePostProcessor.NOTEHEAD;
                }
            }
        }
    }

    private int contact(int independent, boolean shaft) {
        row(7, independent + 1);
        int p = H / 2 * W + 28 + 36 * (7 + independent);
        for (int dy = -8; dy <= 8; dy++)
            for (int dx = -11; dx <= 11; dx++) {
                int q = p + dy * W + dx;
                if (ink[q] == 18) ink[q] = 116;
            }
        if (shaft) {
            for (int dy = 0; dy <= 42; dy++) {
                int q = p + 9 - dy * W;
                ink[q] = 18;
                if (dy >= 5) labels[q] = OmrMeasurePostProcessor.STEM_OR_REST;
            }
        }
        return p;
    }

    @Test public void incompleteHeadRequiresIndependentShaftAndConsensus() {
        int p = contact(3, true);
        assertEquals(OmrMeasurePostProcessor.NOTEHEAD, PageHeadConsensus.recover(labels, ink, W, H, 16)[p]);
        labels[p + 11 - 42 * W] = OmrMeasurePostProcessor.NOTEHEAD;
        assertEquals(0, PageHeadConsensus.recover(labels, ink, W, H, 16)[p]);
    }

    @Test public void weakPatchAloneCannotVote() {
        contact(2, true);
        assertSame(labels, PageHeadConsensus.recover(labels, ink, W, H, 16));
    }

    @Test public void repeatedOmissionsCannotSupplyMissingShaft() {
        int p = contact(3, false);
        assertEquals(0, PageHeadConsensus.recover(labels, ink, W, H, 16)[p]);
    }
}
