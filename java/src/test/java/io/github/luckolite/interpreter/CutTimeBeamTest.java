// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.Arrays;
import org.junit.Test;
import static org.junit.Assert.*;

public class CutTimeBeamTest {
    @Test public void commonTimeNeedsIndependentCentralStroke() {
        byte[] gray = new byte[240 * 180];
        Arrays.fill(gray, (byte) 255);
        for (int y = 80; y <= 144; y += 16) Arrays.fill(gray, 240*y, 240*y+240, (byte) 0);
        for (int y = -24; y <= 24; y++)
            for (int x = -16; x <= 16; x++) {
                if (x > 0 && Math.abs(y) < 9) continue;
                if (x*x/256.0 + y*y/576.0 <= 1 && x*x/100.0 + y*y/324.0 >= 1)
                    gray[(112 + y) * 240 + 126 + x] = 0;
            }
        assertFalse(EnsembleRestInk.cutSign(gray, 240, 180, 129, 78, 16));
        for (int y = 84; y <= 140; y++) Arrays.fill(gray, 240*y+125, 240*y+128, (byte) 0);
        assertTrue(EnsembleRestInk.cutSign(gray, 240, 180, 129, 78, 16));
        assertFalse(EnsembleRestInk.cutSign(gray, 240, 180, 9, 78, 16));
    }

    @Test public void beamNeedsBothStemsAndMoreThanStaffThickness() {
        byte[] gray = new byte[160 * 160];
        Arrays.fill(gray, (byte) 255);
        for (int y = 50; y <= 100; y++) gray[160*y+59] = 0;
        for (int y = 50; y <= 58; y++) Arrays.fill(gray, 160*y+59, 160*y+100, (byte) 0);
        assertFalse(joined(gray));
        for (int y = 50; y <= 104; y++) gray[160*y+99] = 0;
        assertTrue(joined(gray));
        for (int y = 52; y <= 58; y++) Arrays.fill(gray, 160*y+60, 160*y+99, (byte) 255);
        assertFalse(joined(gray));
    }

    private static boolean joined(byte[] gray) {
        return OpenChordHeads.joinedShafts(gray, 160, 160, 50, 100, 90, 104, 16, 1);
    }
}
