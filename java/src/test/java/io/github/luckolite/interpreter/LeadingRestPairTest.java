// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.Arrays;
import org.junit.Test;
import static org.junit.Assert.*;

public class LeadingRestPairTest {
    private static final int W = 240, H = 180;
    private final byte[] gray = new byte[W * H];

    private void zigzag(int x, int y) {
        for (int j = -18; j <= 18; j++) {
            int center = (y+j)*W + x + (j < -6 ? (j+12)/2 : j < 6 ? -j/2 : (j-12)/2);
            Arrays.fill(gray, center-3, center+4, (byte) 0);
        }
    }

    @Test public void findsShiftedCopyAcrossStaffRules() {
        Arrays.fill(gray, (byte) 255);
        zigzag(60, 85);
        zigzag(174, 90);
        for (int y = 61; y < 116; y += 12) Arrays.fill(gray, y*W, (y+1)*W, (byte) 0);
        assertTrue(RepeatedQuarterRests.restCopy(gray, W, H, 60, 85, 178, 85, 12));
        assertFalse(RepeatedQuarterRests.restCopy(gray, W, H, 60, 85, 236, 85, 12));
    }

    @Test public void rejectsEmptyRulesAndCompactNote() {
        Arrays.fill(gray, (byte) 255);
        for (int y = 61; y < 116; y += 12) Arrays.fill(gray, y*W, (y+1)*W, (byte) 0);
        assertFalse(RepeatedQuarterRests.restCopy(gray, W, H, 60, 85, 178, 85, 12));
        zigzag(60, 85);
        for (int j = 80; j < 91; j++) Arrays.fill(gray, j*W+171, j*W+185, (byte) 0);
        assertFalse(RepeatedQuarterRests.restCopy(gray, W, H, 60, 85, 178, 85, 12));
    }
}
