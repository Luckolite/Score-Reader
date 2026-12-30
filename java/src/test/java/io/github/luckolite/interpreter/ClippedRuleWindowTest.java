// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.Arrays;
import org.junit.Test;
import static org.junit.Assert.assertArrayEquals;

/** Broad rule halos reach the next search window in a faint or blurred scan. */
public class ClippedRuleWindowTest {
    private static final int W = 260, H = 190;
    private static final int BOTTOM = 126;

    private float[] local(int sign, int gap, int width, int from, int to, int tone) throws Exception {
        byte[] labels = new byte[W * H], gray = new byte[labels.length];
        Arrays.fill(gray, (byte) 255);
        for (int k = 0; k < 5; k++) {
            int rule = BOTTOM - k * gap;
            for (int dy = from; dy <= to; dy++) {
                int center = (rule + sign * dy) * W + W / 2;
                for (int dx = 17; dx < 17 + width; dx++) {
                    gray[center - dx] = (byte) tone;
                    gray[center + dx] = (byte) tone;
                }
            }
        }
        var c = Class.forName(OmrScoreInterpreter.class.getName() + "$Component");
        var ctor = c.getDeclaredConstructors()[0];
        ctor.setAccessible(true);
        float y = BOTTOM + gap;
        var head = ctor.newInstance(180, 122, 138, (int) y - 6, (int) y + 6, 130f, y);
        var staff = new OmrScoreInterpreter.Staff(BOTTOM - 4 * gap, BOTTOM, gap);
        var method = OmrScoreInterpreter.class.getDeclaredMethod("localStaffPitch",
                byte[].class, byte[].class, int.class, int.class, OmrScoreInterpreter.Staff.class, c);
        method.setAccessible(true);
        return (float[]) method.invoke(null, labels, gray, W, H, staff, head);
    }

    @Test public void clippedNeighborCannotVoteForAFalsePhase() throws Exception {
        for (int sign : new int[]{-1, 1}) for (int tone : new int[]{140, 190}) {
            assertArrayEquals(new float[]{BOTTOM, 10}, local(sign, 10, 14, -4, 2, tone), .001f);
            assertArrayEquals(new float[]{BOTTOM, 12}, local(sign, 12, 18, -5, 2, tone), .001f);
            assertArrayEquals(new float[]{BOTTOM, 14}, local(sign, 14, 24, -6, 2, tone), .001f);
        }
    }

    @Test public void enclosedThinRulesStillRefitInBothDirections() throws Exception {
        for (int sign : new int[]{-1, 1})
            assertArrayEquals(new float[]{BOTTOM + sign * 3, 12}, local(sign, 12, 18, 2, 4, 190), .001f);
    }
}
