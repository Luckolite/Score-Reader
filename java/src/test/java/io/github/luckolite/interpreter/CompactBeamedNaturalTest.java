// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.Arrays;
import org.junit.Test;
import static org.junit.Assert.*;

public class CompactBeamedNaturalTest {
    private static byte[] natural() {
        byte[] gray = new byte[160 * 160];
        Arrays.fill(gray, (byte) 255);
        for (int y = 55; y <= 100; y++) {
            if (y <= 85) Arrays.fill(gray, y * 160 + 80, y * 160 + 82, (byte) 30);
            if (y >= 69) Arrays.fill(gray, y * 160 + 90, y * 160 + 92, (byte) 30);
            if (y >= 69 && y <= 72 || y >= 82 && y <= 85)
                Arrays.fill(gray, y * 160 + 80, y * 160 + 92, (byte) 30);
        }
        return gray;
    }

    @Test public void requiresAnOriginalNaturalAndBothPreparedCrossbars() {
        byte[] raw = natural(), guide = raw.clone();
        assertTrue(PrintedLocalAccidentalInk.compactBeamedNatural(raw, guide, 160, 160, 107, 77, 16, 76));
        assertFalse(PrintedLocalAccidentalInk.compactBeamedNatural(raw, guide, 160, 160, 107, 77, 16, 84));
        Arrays.fill(guide, 80 * 160, 90 * 160, (byte) 255);
        assertFalse(PrintedLocalAccidentalInk.compactBeamedNatural(raw, guide, 160, 160, 107, 77, 16, 76));
        assertFalse(PrintedLocalAccidentalInk.compactBeamedNatural(guide, raw, 160, 160, 107, 77, 16, 76));
    }
}
