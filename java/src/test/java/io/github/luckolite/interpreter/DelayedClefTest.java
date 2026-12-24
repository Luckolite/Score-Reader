// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import org.junit.Test;
import static org.junit.Assert.*;

public class DelayedClefTest {
    private static final int W = 140, H = 180;
    private final byte[] gray = new byte[W * H];

    private void dot(int x, int y) {
        for (int i = -4; i <= 4; i++) for (int j = -4; j <= 4; j++)
            if (i*i + j*j <= 16) gray[(y+j)*W + x+i] = 0;
    }

    @Test public void requiresBothAlignedDotsAndRejectsAShaft() {
        java.util.Arrays.fill(gray, (byte) 255);
        dot(77, 60);
        assertFalse(PairedStaffHeader.ledgerDots(gray, W, H, 40, 60, 130, 20, -10));
        dot(77, 120);
        assertTrue(PairedStaffHeader.ledgerDots(gray, W, H, 40, 60, 130, 20, -10));
        for (int y = 90; y <= 140; y++) for (int x = 74; x <= 80; x++) gray[y*W+x] = 0;
        assertFalse(PairedStaffHeader.ledgerDots(gray, W, H, 40, 60, 130, 20, -10));
    }

    @Test public void shiftsOnlyLineHeadsAndRejectsClippedEdges() {
        java.util.Arrays.fill(gray, (byte) 255);
        dot(77, 50);
        dot(77, 130);
        assertTrue(PairedStaffHeader.ledgerDots(gray, W, H, 40, 60, 130, 20, -9));
        assertFalse(PairedStaffHeader.ledgerDots(gray, W, H, 40, 60, 130, 20, -10));
        assertFalse(PairedStaffHeader.ledgerDots(gray, W, H, 40, 60, H, 20, -10));
        assertFalse(PairedStaffHeader.ledgerDots(gray, W, H, 40, 0, 130, 20, -9));
    }
}
