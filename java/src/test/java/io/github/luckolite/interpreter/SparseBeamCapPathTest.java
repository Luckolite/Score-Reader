// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import static org.junit.Assert.*;
import java.util.Arrays;
import org.junit.Test;

/** A symbolic cap on a neighboring staff rule cannot own the connecting ink. */
public class SparseBeamCapPathTest {
    private static final int W = 150, H = 130;

    private void check(int sign, boolean same) {
        byte[] gray = new byte[W * H], labels = new byte[W * H];
        Arrays.fill(gray, (byte) 250);
        int[] left = {40, 65 + 5 * sign, sign};
        int[] right = {104, 65 + (same ? 5 : -5) * sign, sign};
        for (int x = left[0]; x <= right[0]; x++) {
            for (int d = 0; d <= 4; d++) {
                int i = (65 + d * sign) * W + x;
                gray[i] = 20;
                labels[i] = (byte) (same || x < 90 ? 5 : 4);
                if (!same && x >= 94) {
                    gray[i - sign * W * 16] = 20;
                    labels[i - sign * W * 16] = 5;
                }
            }
        }
        assertTrue(PrintedSingleBeamPath.connects(gray, W, H, left, right, 16));
        assertEquals(same, FilledSparseBeamHead.rootedEnds(labels, gray, W, H, left, right, 16));
        assertEquals(same, FilledSparseBeamHead.rootedEnds(labels, gray, W, H, right, left, 16));
    }

    @Test public void separateRulesCannotSupplyBothRoots() { check(1, false); check(-1, false); }
    @Test public void connectedRailCanSupplyBothRoots() { check(1, true); check(-1, true); }
}
