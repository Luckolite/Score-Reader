// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.Arrays;
import org.junit.Test;
import static org.junit.Assert.*;

public class ClippedStaffFrameTest {
    private static final int W = 1280, H = 480;

    private static byte[] image(int top, int lines, float slope) {
        byte[] g = new byte[W * H];
        Arrays.fill(g, (byte) 255);
        for (int x = 0; x < W; x++) for (int i = 0; i < lines; i++) {
            int center = top + 20 * i + Math.round((x - W/2) * slope);
            for (int y = center - 1; y <= center + 1 && y < H; y++) g[y * W + x] = 0;
        }
        return g;
    }

    @Test public void estimateBottomFromVisibleRulesWithoutCompressingPitch() {
        var gray = image(411, 4, .008f);
        var frame = ClippedStaffFrame.detect(gray, W, H, 19);
        assertNotNull(frame);
        assertEquals(20, frame.gap(), .3);
        assertEquals(491, frame.bottom(), 1);
        assertEquals(.008, frame.slope(), .001);
        assertEquals(495, frame.localBottom(gray, W, H, 1140), 1);
    }

    @Test public void rejectShortFragmentsGapsAndWrongScale() {
        assertNull(ClippedStaffFrame.detect(image(411, 3, 0), W, H, 20));
        assertNull(ClippedStaffFrame.detect(image(374, 4, 0), W, H, 20));
        assertNull(ClippedStaffFrame.detect(image(411, 4, 0), W, H, 14));
        var gray = image(411, 4, 0);
        for (int y = 0; y < H; y++) Arrays.fill(gray, y * W + W/3, (y + 1) * W, (byte) 255);
        assertNull(ClippedStaffFrame.detect(gray, W, H, 20));
    }
}
