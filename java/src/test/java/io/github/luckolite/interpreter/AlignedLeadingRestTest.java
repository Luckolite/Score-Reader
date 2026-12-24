// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.Arrays;
import org.junit.Test;
import static org.junit.Assert.*;

public class AlignedLeadingRestTest {
    private static final int W = 100, H = 230;
    private final byte[] gray = new byte[W * H];

    private void zigzag(int x, int y) {
        for (int j = -18; j <= 18; j++) {
            int center = (y+j)*W + x + (j < -6 ? (j+12)/2 : j < 6 ? -j/2 : (j-12)/2);
            Arrays.fill(gray, center-3, center+4, (byte) 0);
        }
    }

    @Test public void recognizesAlignedRestDespiteStaffSkew() {
        Arrays.fill(gray, (byte) 255);
        zigzag(50, 60);
        zigzag(48, 177);
        for (int y = 36; y <= 84; y += 12) Arrays.fill(gray, y*W, (y+1)*W, (byte) 0);
        assertTrue(ParallelClosingInk.matchingRest(gray, W, H, 50, 60, 180, 12));
        assertFalse(ParallelClosingInk.matchingRest(gray, W, H, 50, 60, 60, 12));
        assertFalse(ParallelClosingInk.matchingRest(gray, W, H, 50, 60, 219, 12));
    }

    @Test public void rejectsHorizontalRulesAndCompactAttack() {
        Arrays.fill(gray, (byte) 255);
        zigzag(50, 60);
        for (int y = 156; y <= 204; y += 12) Arrays.fill(gray, y*W, (y+1)*W, (byte) 0);
        assertFalse(ParallelClosingInk.matchingRest(gray, W, H, 50, 60, 180, 12));
        for (int y = 175; y <= 185; y++) Arrays.fill(gray, y*W+43, y*W+58, (byte) 0);
        assertFalse(ParallelClosingInk.matchingRest(gray, W, H, 50, 60, 180, 12));
    }
}
