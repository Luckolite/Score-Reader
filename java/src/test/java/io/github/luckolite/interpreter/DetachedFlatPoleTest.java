// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.Arrays;
import org.junit.Test;
import static org.junit.Assert.*;

public class DetachedFlatPoleTest {
    private static final int W = 140, H = 150;

    private static boolean reads(boolean pole, boolean rightPole, boolean filled, boolean foot, boolean paper) {
        byte[] labels = new byte[W * H], gray = new byte[W * H];
        Arrays.fill(gray, (byte) 250);
        for (int y = 48; y <= 92; y++) {
            for (int x = 40; x <= 56; x++) {
                boolean spine = x <= 42 && (y < 66 && pole || y >= 68);
                boolean arc = y >= 68 && y <= 83 && (y < 73 || x > 53 || y > 80 || filled);
                boolean tail = y > 83 && y <= 90 && x <= 56 - (y - 83) * 2;
                if (spine || arc || tail || rightPole && x == 54) {
                    labels[y * W + x] = OmrMeasurePostProcessor.CLEF_OR_KEY;
                    if ((paper || y >= 68) && (foot || y < 86)) gray[y * W + x] = 50;
                }
            }
        }
        return ChordAccidentalEvidence.detachedFlatPole(labels, gray, W, H, 40, 56, 68, 92, 80, 20);
    }

    @Test public void splitShaftMustOwnAnOpenBowlAndPrintedFoot() {
        assertTrue(reads(true, false, false, true, true));
        assertFalse(reads(false, false, false, true, true));
        assertFalse(reads(true, true, false, true, true));
        assertFalse(reads(true, false, true, true, true));
        assertFalse(reads(true, false, false, false, true));
        assertFalse(reads(true, false, false, true, false));
    }
}
