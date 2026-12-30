// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.Arrays;
import org.junit.Test;
import static org.junit.Assert.*;

public class RaisedDoubleFlagTest {
    // Test shapes are drawn in staff spaces, independently of any score.
    private static final int W = 140;
    private static byte[] drawing(int gap, boolean topBulb, boolean lowerBulb, boolean breakPost) {
        byte[] page = new byte[W * W];
        Arrays.fill(page, (byte) 255);
        for (int y = 0; y < W; y++) {
            float v = (y - 8f) / gap;
            for (int x = 0; x < W; x++) {
                float u = (x - 70f) / gap;
                boolean shaft = v > .62f && v < 3.46f && Math.abs(u - (.84f - .42f * v)) < .15f;
                boolean bulb = topBulb && Math.hypot(u + .24f, v - .8f) < .32f
                        || lowerBulb && Math.hypot(u + .66f, v - 1.8f) < .32f;
                boolean rule = Math.abs(v - Math.round(v)) < .07f;
                if (rule || bulb || shaft && !(breakPost && v > 1.2f && v < 1.4f))
                    page[y * W + x] = 0;
            }
        }
        return page;
    }

    private static boolean check(int g, boolean a, boolean b, boolean broken) {
        return FlaggedRestContourEvidence.raisedDoubleFlag(drawing(g, a, b, broken), W,
                70 - g, 70 + g / 2, 8 + g / 2, 8 + Math.round(3.43f * g), 8, g);
    }

    @Test public void bothBulbsMustFollowTheSameSlopingPost() {
        for (int g : new int[]{12, 14, 18, 23}) {
            assertTrue(check(g, true, true, false));
            assertFalse(check(g, false, true, false));
            assertFalse(check(g, true, false, false));
            assertFalse(check(g, true, true, true));
        }
    }
}
