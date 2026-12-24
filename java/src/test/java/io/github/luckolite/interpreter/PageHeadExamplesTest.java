// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.Arrays;
import java.util.List;
import org.junit.Test;
import static org.junit.Assert.*;

public final class PageHeadExamplesTest {
    private static final int W = 280, H = 180, Y = 100, GAP = 16;
    private static final class Crop {
        final byte[] gray = new byte[W * H], labels = new byte[W * H];

        Crop() {
            Arrays.fill(gray, (byte) 255);
            for (int y = Y - 32; y <= Y + 32; y += 16) {
                Arrays.fill(gray, y * W, (y + 1) * W, (byte) 95);
                Arrays.fill(labels, y * W, (y + 1) * W, OmrMeasurePostProcessor.STAFF);
            }
        }

        void print(int x, boolean labelled) {
            for (int dy = -8; dy <= 8; dy++) for (int dx = -12; dx <= 12; dx++) {
                double offset = dx;
                if (offset * offset / 100 + dy * dy / 64.0 > 1) continue;
                int i = (Y + dy) * W + x + dx;
                gray[i] = 12;
                if (labelled) labels[i] = OmrMeasurePostProcessor.NOTEHEAD;
            }
            for (int y = Y - 48; y <= Y + 5; y++) {
                int i = y * W + x + 9;
                gray[i] = 12;
                if (labels[i] != OmrMeasurePostProcessor.NOTEHEAD)
                    labels[i] = OmrMeasurePostProcessor.STEM_OR_REST;
            }
        }

        List<OrphanStemHeads.Head> find() {
            return OrphanStemHeads.find(labels, gray, W, H,
                    List.of(new OmrScoreInterpreter.Staff(Y - 32, Y + 32, GAP)));
        }
    }

    @Test public void requiresTwoIndependentPrintedExamples() {
        Crop p = new Crop();
        p.print(65, false);
        assertTrue(p.find().isEmpty());
        p.print(135, true);
        assertTrue(p.find().isEmpty());
        p.print(205, true);
        var found = p.find();
        assertEquals(1, found.size());
        assertEquals(65, found.get(0).x(), 1);
        assertEquals(Y, found.get(0).y(), 1);
    }

    @Test public void repeatedInkCannotSupplyAnotherStemOrReplaceAnOwnedHead() {
        Crop p = new Crop();
        p.print(65, true);
        p.print(135, true);
        p.print(205, true);
        assertTrue(p.find().isEmpty());
        for (int y = 0; y < H; y++) Arrays.fill(p.labels, y * W + 35, y * W + 100, (byte) 0);
        assertTrue(p.find().isEmpty());
    }
}
