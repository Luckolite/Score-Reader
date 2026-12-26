// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import static org.junit.Assert.assertEquals;

import java.util.Arrays;
import java.util.List;
import org.junit.Test;

public class FaintFlaggedRestShoulderTest {
    private static final int WIDTH = 85;
    private static final int HEIGHT = 70;
    private static final int MIN_Y = 21;
    private static final int MAX_Y = 50;
    private static final int LEFT = 31;
    private static final int RIGHT = 44;
    private static final float GAP = 12.75f;

    @Test
    public void sameOpticalSeamRestoresFaintLowerBulbAcrossPaddingPhases() {
        assertEquals(List.of(24, 35), lobes(0, 204, 195, true));
        assertEquals(List.of(24, 35), lobes(1, 204, 195, true));
        assertEquals(List.of(24, 35), lobes(2, 204, 195, true));
    }

    @Test
    public void paperWhiteGapsDoNotJoinSeparateStrokes() {
        assertEquals(List.of(24), lobes(0, 245, 195, true));
        assertEquals(List.of(24), lobes(0, 204, 245, true));
    }

    @Test
    public void bothShouldersNeedToMeetTheVisibleLowerCore() {
        assertEquals(List.of(24), lobes(0, 204, 195, false));
    }

    private static List<Integer> lobes(int padding, int upperTone, int lowerTone, boolean connected) {
        int width = WIDTH + padding, left = LEFT + padding, right = RIGHT + padding;
        int seam = 38 + padding;
        byte[] gray = new byte[width * HEIGHT];
        Arrays.fill(gray, (byte) 250);
        for (int y = 23; y <= 25; y++)
            Arrays.fill(gray, y * width + 32 + padding, y * width + 39 + padding, (byte) 100);
        for (int y = 34; y <= 35; y++)
            Arrays.fill(gray, y * width + 35 + padding, y * width + 41 + padding, (byte) 140);
        gray[34 * width + seam] = (byte) upperTone;
        gray[35 * width + seam] = (byte) lowerTone;
        Arrays.fill(gray, 36 * width + 33 + padding, 36 * width + 41 + padding, (byte) 120);
        if (!connected) gray[36 * width + seam] = (byte) 250;
        int[] ink = new int[HEIGHT];
        for (int y = MIN_Y; y <= MAX_Y; y++) {
            for (int x = left; x <= right; x++) {
                if ((gray[y * width + x] & 255) < 170) ink[y]++;
            }
        }
        boolean[] line = new boolean[HEIGHT];
        List<Integer> visible = FlaggedRestContourEvidence.restBulbs(ink, line, 0, MIN_Y, MAX_Y, GAP, true);
        assertEquals(List.of(24), visible);
        return FlaggedRestContourEvidence.faintLowerBulb(gray, width, left, right,
                0, MIN_Y, MAX_Y, GAP, ink, line, visible);
    }
}
