// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.Arrays;
import org.junit.Test;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class LeftOfPrintedStaffArtworkTest {
    private static final int W = 180, H = 145, TOP = 28;

    private byte[] page(int start, int end) {
        byte[] gray = new byte[W * H];
        Arrays.fill(gray, (byte) 229);
        for (int i = 0; i < 5; i++) {
            int row = (TOP + 16 * i) * W;
            Arrays.fill(gray, row + start, row + end, (byte) 115);
        }
        for (int y = 48; y < 60; y++)
            Arrays.fill(gray, y * W + 20, y * W + 29, (byte) 178);
        return gray;
    }

    private boolean proves(byte[] gray) {
        return LeftOfPrintedStaffArtwork.proves(gray, W, H, 20, 28, 48, 59, TOP, 16, 170);
    }

    @Test public void rejectsPaleArtworkAheadOfACompleteStaff() {
        assertTrue(proves(page(57, 161)));
    }

    @Test public void keepsPaleHeadOnAnEarlierStaff() {
        assertFalse(proves(page(8, 161)));
    }

    @Test public void keepsDarkHeadAtAClippedSystemEdge() {
        byte[] gray = page(57, 161);
        gray[53 * W + 22] = 115;
        assertFalse(proves(gray));
    }

    @Test public void needsContinuousStaffInsteadOfDecorativeFragments() {
        assertFalse(proves(page(57, 68)));
    }
}
