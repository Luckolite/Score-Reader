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

    private static void erase(Staff s, int center, boolean leaveRim) {
        for (int y = -8; y <= 8; y++) {
            for (int x = -11; x <= (leaveRim ? 4 : 11); x++) {
                int p = center + y * W + x;
                if (s.labels[p] == OmrMeasurePostProcessor.NOTEHEAD) s.labels[p] = 0;
            }
        }
    }

    @Test public void separatedIslandsEachNeedTheirOwnStem() {
        int other = TARGET - 4 * 38;
        for (int dir : new int[] {-1, 1}) {
            Staff s = new Staff(dir, 44);
            erase(s, other, false);
            var fixed = s.recover();
            assertEquals(OmrMeasurePostProcessor.NOTEHEAD, fixed[TARGET]);
            assertEquals(OmrMeasurePostProcessor.NOTEHEAD, fixed[other]);
            assertSame(fixed, PageHeadConsensus.recover(fixed, s.ink, W, H, GAP));
            s.ink[other + dir * (9 - 11 * W)] = (byte) 255;
            var one = s.recover();
            assertEquals(OmrMeasurePostProcessor.NOTEHEAD, one[TARGET]);
            assertEquals(0, one[other]);
        }
    }

    @Test public void restoresCompatibleHeadRimsWithoutMutatingStemOrImage() {
        int other = TARGET - 4 * 38;
        Staff s = new Staff(1, 44);
        erase(s, other, true);
        byte[] before = s.labels.clone(), ink = s.ink.clone();
        var fixed = s.recover();
        assertEquals(OmrMeasurePostProcessor.NOTEHEAD, fixed[other]);
        assertEquals(OmrMeasurePostProcessor.STEM_OR_REST, fixed[other + 9]);
        assertArrayEquals(before, s.labels);
        assertArrayEquals(ink, s.ink);
        for (int p = 0; p < before.length; p++) if (before[p] != 0) assertEquals(before[p], fixed[p]);
    }

    private static void dimHead(Staff s, int center) {
        for (int y = -14; y <= 14; y++) {
            for (int x = -14; x <= 14; x++) {
                int p = center + y * W + x;
                s.ink[p] = (byte) ((s.ink[p] & 255) < 150 ? 42 : 218);
            }
        }
    }

    @Test public void twoWeakContactsDoNotValidateEachOther() {
        Staff s = new Staff(1, 44);
        int other = TARGET - 4 * 38;
        erase(s, other, false);
        dimHead(s, other);
        var oneWeak = s.recover();
        assertEquals(OmrMeasurePostProcessor.NOTEHEAD, oneWeak[other]);
        dimHead(s, TARGET);
        assertSame(s.labels, s.recover());
    }

    @Test public void neighboringLabelOutsideTheTemplateIsNotAPartialHead() {
        Staff s = new Staff(1, 44);
        for (int x = -6; x <= 6; x++)
            s.labels[TARGET + 10 * W + x] = OmrMeasurePostProcessor.NOTEHEAD;
        assertSame(s.labels, s.recover());
    }

    @Test public void allowsOnePixelRimDisplacementOnlyWithDirectOverlap() {
        Staff s = new Staff(1, 44);
        int rim = TARGET + 8 * W - 4;
        for (int x = -2; x <= 1; x++) s.labels[rim + x] = OmrMeasurePostProcessor.NOTEHEAD;
        assertSame(s.labels, s.recover());
        s.labels[rim - W] = s.labels[rim - W + 1] = OmrMeasurePostProcessor.NOTEHEAD;
        assertEquals(OmrMeasurePostProcessor.NOTEHEAD, s.recover()[TARGET]);
    }

    @Test public void onePixelStemDriftRequiresConnectedLabelledCorner() {
        for (int dir : new int[] {-1, 1}) {
            Staff s = new Staff(dir, 44);
            for (int i = 13; i <= 44; i++) {
                int p = TARGET + dir * (9 - W * i);
                s.ink[p + dir] = 12;
                s.labels[p + dir] = OmrMeasurePostProcessor.STEM_OR_REST;
                if (i > 13) {
                    s.ink[p] = (byte) 248;
                    s.labels[p] = 0;
                }
            }
            assertEquals(OmrMeasurePostProcessor.NOTEHEAD, s.recover()[TARGET]);
            int contact = TARGET + dir * (10 - W * 13);
            s.labels[contact] = 0;
            assertSame(s.labels, s.recover());
            s.labels[contact] = OmrMeasurePostProcessor.STEM_OR_REST;
            s.ink[contact] = (byte) 248;
            assertSame(s.labels, s.recover());
        }
    }
}
