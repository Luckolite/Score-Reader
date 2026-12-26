// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import static org.junit.Assert.*;

import java.util.Arrays;
import org.junit.Test;

public class TaperedBeamEndTest {
    private static final int SIZE = 240, X = 120, Y = 132;
    private final byte[] labels = new byte[SIZE * SIZE];
    private final byte[] gray = new byte[labels.length];
    private final byte[] raw = new byte[labels.length];

    private void mark(int x, int y, byte label, int shade) {
        int p = y * SIZE + x;
        labels[p] = label;
        gray[p] = raw[p] = (byte) shade;
    }

    private void pair(int gap, int side) {
        Arrays.fill(labels, (byte) 0);
        Arrays.fill(gray, (byte) 255);
        Arrays.fill(raw, (byte) 255);
        int reach = gap * 3;
        for (int i = 0; i <= 3 * gap; i++) {
            mark(X, Y - i, OmrMeasurePostProcessor.STEM_OR_REST, 140);
            mark(X + reach * side, Y - gap - i, OmrMeasurePostProcessor.STEM_OR_REST, 140);
        }
        for (int d = -gap / 2; d <= reach; d++) {
            int center = Y - Math.round(d / 3f);
            int half = Math.round(.32f * gap - Math.max(0, d) * .065f);
            for (int k = -half; k <= half; k++)
                mark(X + d * side, center + k,
                        d < gap / 2 ? OmrMeasurePostProcessor.NOTEHEAD : OmrMeasurePostProcessor.SYMBOL, 60);
        }
    }

    private boolean matches(int gap) {
        return BeamStripEvidence.taperedEnd(labels, gray, raw, SIZE, SIZE, X, Y, gap);
    }

    @Test public void bothDirectionsAndSeveralSizes() {
        for (int gap : new int[] {10, 16, 22})
            for (int side : new int[] {-1, 1}) {
                pair(gap, side);
                assertTrue(matches(gap));
            }
    }

    @Test public void shaftBeyondTipPreservesChord() {
        pair(16, 1);
        mark(X, Y + 12, OmrMeasurePostProcessor.STEM_OR_REST, 90);
        assertFalse(matches(16));
    }

    @Test public void bothShaftsAndBothPlanesRequired() {
        pair(16, 1);
        raw[(Y - 16) * SIZE + X] = -1;
        assertFalse(matches(16));
        pair(16, 1);
        gray[(Y - 32) * SIZE + X + 48] = -1;
        assertFalse(matches(16));
    }

    @Test public void separateBranchOrMissingRailVetoes() {
        pair(16, 1);
        mark(X + 10, Y - 18, OmrMeasurePostProcessor.SYMBOL, 135);
        assertFalse(matches(16));
        pair(16, 1);
        raw[(Y - 8) * SIZE + X + 24] = -1;
        assertFalse(matches(16));
        pair(16, 1);
        mark(X - 13, Y, OmrMeasurePostProcessor.SYMBOL, 55);
        assertFalse(matches(16));
    }
}
