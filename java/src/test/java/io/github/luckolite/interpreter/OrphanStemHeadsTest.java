// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.Arrays;
import java.util.List;
import org.junit.Test;
import static org.junit.Assert.*;

public final class OrphanStemHeadsTest {
    private static final int SIZE = 264, X = 132, Y = 132;

    private static final class Page {
        final byte[] gray = new byte[SIZE * SIZE], labels = new byte[SIZE * SIZE];
        final int gap, far, stem;
        final List<OmrScoreInterpreter.Staff> staffs;

        Page(int gap, int direction) {
            this.gap = gap;
            stem = X + direction * Math.round(.55f * gap);
            far = Y - direction * 3 * gap;
            staffs = List.of(new OmrScoreInterpreter.Staff(Y - 2 * gap, Y + 2 * gap, gap));
            Arrays.fill(gray, (byte) 248);
            for (int i = -2; i <= 2; i++) {
                int start = SIZE * (Y + i * gap);
                Arrays.fill(gray, start + 20, start + SIZE - 20, (byte) 85);
                Arrays.fill(labels, start + 20, start + SIZE - 20, OmrMeasurePostProcessor.STAFF);
            }
            for (int p = -Math.round(.10f * gap); p <= 3 * gap; p++) {
                int at = (Y - p * direction) * SIZE + stem;
                gray[at] = 10;
                labels[at] = OmrMeasurePostProcessor.STEM_OR_REST;
            }
        }

        void oval() {
            for (int dy = -gap; dy <= gap; dy++)
                for (int dx = -gap; dx <= gap; dx++)
                    if (Math.pow((dx + .5 * dy) / (.6 * gap), 2)
                            + Math.pow(dy / (.45 * gap), 2) <= 1)
                        gray[(Y + dy) * SIZE + X + dx] = 10;
        }

        List<OrphanStemHeads.Head> find() {
            return OrphanStemHeads.find(labels, gray, SIZE, SIZE, staffs);
        }
    }

    @Test public void tiltedOvalWithIndependentStemInEitherDirection() {
        for (int gap : new int[]{10, 14, 18, 24}) for (int direction : new int[]{-1, 1}) {
            var p = new Page(gap, direction);
            p.oval();
            var ink = p.gray.clone();
            var labels = p.labels.clone();
            var result = p.find();
            assertEquals(gap + "/" + direction, 1, result.size());
            assertEquals(X, result.get(0).x(), gap * .14f);
            assertEquals(Y, result.get(0).y(), gap * .18f);
            assertArrayEquals(ink, p.gray);
            assertArrayEquals(labels, p.labels);
        }
    }

    @Test public void eitherEndpointAlreadyOwnedBlocksTheRecovery() {
        var p = new Page(16, 1);
        p.oval();
        p.labels[Y * SIZE + X] = OmrMeasurePostProcessor.NOTEHEAD;
        assertTrue(p.find().isEmpty());
        p.labels[Y * SIZE + X] = OmrMeasurePostProcessor.CLEF_OR_KEY;
        assertTrue(p.find().isEmpty());
        p.labels[Y * SIZE + X] = 0;
        p.labels[p.far * SIZE + p.stem + 9] = OmrMeasurePostProcessor.NOTEHEAD;
        assertTrue(p.find().isEmpty());
    }

    @Test public void hollowOrUnassignedInkCannotBecomeAFilledHead() {
        var p = new Page(16, -1);
        p.oval();
        for (int dy = -3; dy <= 3; dy++)
            Arrays.fill(p.gray, (Y + dy) * SIZE + X - 4, (Y + dy) * SIZE + X + 5, (byte) 255);
        assertTrue(p.find().isEmpty());
        p.oval();
        Arrays.fill(p.labels, (byte) 0);
        assertTrue(p.find().isEmpty());
    }

    @Test public void restBlockBeamAndBareBarlineStaySilent() {
        for (int direction : new int[]{-1, 1}) {
            var p = new Page(16, direction);
            assertTrue(p.find().isEmpty());
            for (int dy = -5; dy <= 5; dy++)
                Arrays.fill(p.gray, (Y + dy) * SIZE + X - 10, (Y + dy) * SIZE + X + 11, (byte) 20);
            assertTrue(p.find().isEmpty());
            for (int dx = -60; dx <= 60; dx++)
                for (int dy = -4; dy <= 4; dy++)
                    p.gray[(Y + dy - dx / 3) * SIZE + X + dx] = 10;
            assertTrue(p.find().isEmpty());
        }
    }

    @Test public void invalidScalesAndCroppedImagesAreIgnored() {
        for (int gap : new int[]{7, 27}) {
            var p = new Page(gap, 1);
            p.oval();
            assertTrue(p.find().isEmpty());
            assertTrue(OrphanStemHeads.find(p.labels, p.gray, SIZE, SIZE - 1, p.staffs).isEmpty());
            assertTrue(OrphanStemHeads.find(p.labels, p.gray, SIZE, SIZE, List.of()).isEmpty());
        }
    }

    @Test public void insideChordRequiresBothPartnerAndContinuingStem() {
        for (int dir : new int[]{1, -1}) {
            var p = new Page(16, dir);
            p.oval();
            int anchor = Y + dir * 32;
            for (int i = 0; i <= 32; i++) {
                int at = (Y + dir * i) * SIZE + p.stem;
                p.gray[at] = 20;
                p.labels[at] = OmrMeasurePostProcessor.STEM_OR_REST;
            }
            var found = new java.util.ArrayList<OrphanStemHeads.Head>();
            OrphanStemHeads.interior(p.labels, p.gray, SIZE, SIZE, X, anchor, 16, found);
            assertTrue(found.isEmpty());
            p.labels[anchor * SIZE + X] = OmrMeasurePostProcessor.NOTEHEAD;
            OrphanStemHeads.interior(p.labels, p.gray, SIZE, SIZE, X, anchor, 16, found);
            assertEquals(1, found.size());
            assertEquals(Y, found.get(0).y());
            found.clear();
            p.labels[Y * SIZE + X] = OmrMeasurePostProcessor.NOTEHEAD;
            OrphanStemHeads.interior(p.labels, p.gray, SIZE, SIZE, X, anchor, 16, found);
            assertTrue(found.isEmpty());
            p.labels[Y * SIZE + X] = 0;
            for (int i = 1; i <= 24; i++) p.gray[(Y - dir * i) * SIZE + p.stem] = (byte) 255;
            OrphanStemHeads.interior(p.labels, p.gray, SIZE, SIZE, X, anchor, 16, found);
            assertTrue(found.isEmpty());
        }
    }

    @Test public void thickLedgerOnContinuousChordStemNeedsAnOvalBeyondTheRule() {
        for (int dir : new int[]{1, -1}) {
            var p = new Page(16, dir);
            int anchor = Y + dir * 32;
            p.labels[anchor * SIZE + X] = OmrMeasurePostProcessor.NOTEHEAD;
            for (int i = 0; i <= 32; i++) {
                int at = (Y + dir * i) * SIZE + p.stem;
                p.gray[at] = 20;
                p.labels[at] = OmrMeasurePostProcessor.STEM_OR_REST;
            }
            // A thick printed ledger with slightly rising feathered edges.
            for (int dx = -14; dx <= 14; dx++) {
                int shift = dx < -5 ? 1 : dx > 5 ? -1 : 0;
                for (int dy = -4; dy <= 4; dy++)
                    p.gray[(Y + dy + shift) * SIZE + X + dx] = 25;
            }
            var found = new java.util.ArrayList<OrphanStemHeads.Head>();
            OrphanStemHeads.interior(p.labels, p.gray, SIZE, SIZE, X, anchor, 16, found);
            assertTrue(found.isEmpty());
            p.oval();
            OrphanStemHeads.interior(p.labels, p.gray, SIZE, SIZE, X, anchor, 16, found);
            assertEquals(1, found.size());
        }
    }

}
