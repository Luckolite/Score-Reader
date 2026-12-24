// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import static org.junit.Assert.*;
import java.util.Arrays;
import org.junit.Test;

public final class SingleStemInkTest {
    private static final int W = 412, H = 144, GAP = 16;
    private static final int TARGET = W * (H / 2) + 340;

    private static final class Staff {
        final byte[] labels = new byte[W * H];
        final byte[] ink = new byte[W * H];

        Staff(int dir, int stemLength) {
            Arrays.fill(ink, (byte) 248);
            for (int i = 0; i < 9; i++) {
                int center = TARGET - 38 * i;
                for (int y = -8; y <= 8; y++) {
                    for (int x = -11; x <= 11; x++) {
                        if ((x + .5 * y) * (x + .5 * y) + 1.8 * y * y > 100) continue;
                        int p = center + y * W + x;
                        ink[p] = 12;
                        if (i != 0) labels[p] = OmrMeasurePostProcessor.NOTEHEAD;
                    }
                }
                for (int d = 0; d <= (i == 0 ? stemLength : 44); d++) {
                    int p = center + dir * (9 - d * W);
                    ink[p] = 12;
                    labels[p] = OmrMeasurePostProcessor.STEM_OR_REST;
                }
            }
        }

        byte[] recover() {
            return PageHeadConsensus.recover(labels, ink, W, H, GAP);
        }
    }

    @Test public void oneMissingHeadWithNarrowAttachedStemInEitherDirection() {
        for (int dir : new int[] {-1, 1}) {
            Staff s = new Staff(dir, 44);
            byte[] before = s.labels.clone(), image = s.ink.clone();
            var recovered = s.recover();
            assertEquals(OmrMeasurePostProcessor.NOTEHEAD, recovered[TARGET]);
            assertEquals(OmrMeasurePostProcessor.STEM_OR_REST, recovered[TARGET + dir * 9]);
            assertArrayEquals(before, s.labels);
            assertArrayEquals(image, s.ink);
            assertSame(recovered, PageHeadConsensus.recover(recovered, s.ink, W, H, GAP));
        }
    }

    @Test public void isolatedPatchWithoutSufficientStemIsNotEnough() {
        Staff s = new Staff(1, 12);
        assertSame(s.labels, s.recover());
        Staff broken = new Staff(1, 44);
        broken.ink[TARGET + 9 - 11 * W] = (byte) 255;
        assertSame(broken.labels, broken.recover());
    }

    @Test public void oppositeBeamEndIsNotAnotherHead() {
        Staff s = new Staff(-1, 44);
        for (int y = -6; y <= 6; y++) {
            int p = TARGET + y * W + 13;
            Arrays.fill(s.ink, p, p + 20, (byte) 18);
            Arrays.fill(s.labels, p, p + 20, OmrMeasurePostProcessor.SYMBOL);
        }
        assertFalse(SingleStemInk.supports(s.labels, s.ink, W, H, TARGET, GAP));
        assertSame(s.labels, s.recover());
    }

    @Test public void unsafeMarginsAndUnlabelledThickRulesAreRejected() {
        Staff s = new Staff(1, 44);
        assertFalse(SingleStemInk.supports(s.labels, s.ink, W, H, W + 1, GAP));
        for (int y = 0; y <= 44; y++) {
            int p = TARGET + 9 - y * W;
            Arrays.fill(s.ink, p - 8, p + 9, (byte) 18);
        }
        assertFalse(SingleStemInk.supports(s.labels, s.ink, W, H, TARGET, GAP));
    }
}
