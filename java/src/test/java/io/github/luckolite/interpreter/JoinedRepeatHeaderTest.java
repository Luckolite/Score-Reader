// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import static org.junit.Assert.assertEquals;

import java.util.Arrays;
import org.junit.Test;

public class JoinedRepeatHeaderTest {
    private static final int W = 420, H = 240;
    private final byte[] source = new byte[W * H];
    private final byte[] labels = new byte[W * H];

    public JoinedRepeatHeaderTest() {
        Arrays.fill(source, (byte) 255);
        box(source, 172, 20, 182, 216, 0);
        box(source, 188, 20, 191, 216, 0);
        for (int top : new int[]{20, 160}) {
            box(labels, 28, top, 44, top + 56, 3);
            for (int i = 0; i < 5; i++) box(source, 10, top + 14*i, 390, top + 14*i + 1, 0);
            for (int y : new int[]{top + 21, top + 35}) box(source, 199, y - 4, 207, y + 4, 0);
        }
    }

    private static void box(byte[] image, int x, int y, int right, int bottom, int value) {
        for (int row = y; row <= bottom; row++)
            Arrays.fill(image, row * W + x, row * W + right + 1, (byte) value);
    }

    private int end(byte[] prepared) {
        var proof = OmrMeasurePostProcessor.joinedRepeat(labels, prepared, source, W, H, 10, 400, 14, 20, 216);
        return proof == null ? -1 : proof.right();
    }

    @Test public void sharedIncomingRepeat() {
        assertEquals(207, end(source.clone()));
    }

    @Test public void missingDotOrSingleRasterIsNotEnough() {
        var copy = source.clone();
        box(copy, 199, 190, 207, 200, 255);
        assertEquals(-1, end(copy));
        assertEquals(-1, end(source));
    }

    @Test public void earlierAttackOrMissingClefPreservesMusic() {
        box(labels, 106, 38, 120, 48, 2);
        assertEquals(-1, end(source.clone()));
        box(labels, 106, 38, 120, 48, 0);
        box(labels, 28, 160, 44, 216, 0);
        assertEquals(-1, end(source.clone()));
    }

    @Test public void disconnectedRuleDoesNotQualify() {
        box(source, 170, 90, 192, 140, 255);
        assertEquals(-1, end(source.clone()));
    }
}
