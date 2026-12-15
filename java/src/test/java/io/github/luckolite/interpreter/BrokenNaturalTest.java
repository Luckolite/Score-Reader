// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.Arrays;
import org.junit.Test;
import static org.junit.Assert.*;

public class BrokenNaturalTest {
    @Test public void interruptedRightStemStillNeedsTwoCrossbarsAndDescendingTail() {
        byte[] ink = new byte[10000], labels = new byte[10000];
        Arrays.fill(ink, (byte) 245);
        for (int y = 24; y <= 62; y++) mark(ink, labels, 46, y);
        for (int y = 63; y <= 70; y++) mark(ink, labels, 58, y);
        for (int x = 46; x <= 58; x++) {
            int slope = (x - 46) / 4;
            for (int y = 36; y <= 40; y++) mark(ink, labels, x, y - slope);
            for (int y = 57; y <= 61; y++) mark(ink, labels, x, y - slope);
        }
        assertTrue(matches(labels, ink));
        byte[] flat = ink.clone();
        for (int y = 32; y <= 41; y++) Arrays.fill(flat, y*100+49, y*100+60, (byte) 245);
        assertFalse(matches(labels, flat));
        byte[] closed = ink.clone();
        for (int y = 37; y <= 62; y++) Arrays.fill(closed, y*100+56, y*100+60, (byte) 0);
        assertFalse(matches(labels, closed));
        Arrays.fill(ink, 6300, 7100, (byte) 245);
        assertFalse(matches(labels, ink));
    }

    private static boolean matches(byte[] labels, byte[] ink) {
        return OmrScoreInterpreter.brokenNaturalInk(labels, ink, 100, 50, 50, 20);
    }

    private static void mark(byte[] ink, byte[] labels, int x, int y) {
        ink[y*100+x] = 0;
        labels[y*100+x] = OmrMeasurePostProcessor.CLEF_OR_KEY;
    }
}
