// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.Arrays;
import org.junit.Test;
import static org.junit.Assert.assertEquals;

public class DisplacedChordShaftTest {
    private int check(int gap, int side, boolean flag, boolean head, boolean rule) {
        int width = 8 * gap, height = 8 * gap, x = width / 2;
        byte[] gray = new byte[width * height], labels = new byte[gray.length];
        Arrays.fill(gray, (byte) 255);
        int stem = x + side * (gap / 2);
        int top = 2 * gap, bottom = 6 * gap;
        for (int y = top; y <= bottom; y++) {
            if (rule) gray[y * width + x] = 0;
            gray[y * width + stem] = 0;
            labels[y * width + stem] = 1;
        }
        for (int dy = 0; dy < gap; dy++)
            for (int dx = 1; dx <= gap; dx++) {
                int h = ((side > 0 ? bottom : top) - side * dy) * width + stem - side * dx;
                int f = ((side > 0 ? top : bottom) + side * dy) * width + stem + side * dx;
                if (head && dy < gap * .7) { gray[h] = 0; labels[h] = 2; }
                if (flag && dx <= gap * .5) { gray[f] = 0; labels[f] = 5; }
            }
        return OmrMeasurePostProcessor.displacedStem(labels, gray, width, height, x, top, bottom, gap);
    }

    @Test public void onlyAnOffsetFlaggedShaftWithNoRuleCanDisplaceACut() {
        for (int side : new int[] {-1, 1})
            for (int gap = 6; gap <= 23; gap++) {
                assertEquals(side, check(gap, side, true, true, false));
                assertEquals(0, check(gap, side, true, true, true));
                assertEquals(0, check(gap, side, false, true, false));
                assertEquals(0, check(gap, side, true, false, false));
            }
    }
}
