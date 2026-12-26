// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.Arrays;
import org.junit.Test;
import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertNull;

public final class FadedStandingPlateFringeTest {
    private static final int HEIGHT = 150;
    private static final int GAP = 20;
    private static final int STAFF_TOP = 40;
    private static final int BAND_TOP = 45;

    @Test
    public void straightFadingPlateSurvivesConnectedNeighboringRuleFringe() {
        for (int phase = 0; phase < 3; phase++)
            assertArrayEquals(new int[] {70, 79}, find(phase, false, false));
    }

    @Test
    public void darkCapAndUnconnectedInkCannotMasqueradeAsFade() {
        assertNull(find(0, true, false));
        assertNull(find(0, false, true));
    }

    private static int[] find(int pad, boolean darkCap, boolean disconnected) {
        int width = 320 + pad, left = 142 + pad, right = left + 25;
        byte[] gray = new byte[width * HEIGHT];
        Arrays.fill(gray, (byte) 247);
        for (int y = STAFF_TOP; y <= STAFF_TOP + 4 * GAP; y += GAP)
            ink(gray, width, y, 30, width - 30, 28);
        if (!disconnected) ink(gray, width, 61, left + 4, left + 8, 119);
        ink(gray, width, 62, left + 4, left + 8, 155);
        ink(gray, width, 69, left + 4, left + 19, darkCap ? 92 : 160);
        for (int y = 70; y < 80; y++) ink(gray, width, y, left, right, 72);
        int[] maskInk = new int[HEIGHT - BAND_TOP];
        maskInk[62 - BAND_TOP] = 5;
        maskInk[69 - BAND_TOP] = 16;
        for (int y = 70; y < 80; y++) maskInk[y - BAND_TOP] = 26;
        return HalfRestRuleBody.find(gray, width, HEIGHT, STAFF_TOP, GAP, left, right, BAND_TOP, maskInk);
    }

    private static void ink(byte[] gray, int width, int row, int left, int right, int tone) {
        Arrays.fill(gray, row * width + left, row * width + right + 1, (byte) tone);
    }
}
