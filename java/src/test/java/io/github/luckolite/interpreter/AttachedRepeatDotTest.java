// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import org.junit.Test;

public final class AttachedRepeatDotTest {
    private static final int W = 600, H = 490, GAP = 14, EDGE = 230;
    private static final int[] TOP = {85, 218, 351};
    @Test
    public void attachedDotsNeedIndependentSupportOnTwoStaves() {
        byte[] image = new byte[W * H];
        Arrays.fill(image, (byte) 255);
        var staffs = new ArrayList<PlayingTechniqueDetector.Staff>();
        for (int i = 0; i < TOP.length; i++) {
            int top = TOP[i];
            staffs.add(new PlayingTechniqueDetector.Staff(top, top + 4 * GAP, GAP, i, 3));
            for (int k = 0; k < 5; k++) {
                int y = top + k * GAP;
                ink(image, y, 40, 550);
                ink(image, y + 1, 40, 550);
            }
            for (int y = top; y < top + 4 * GAP + 2; y++) {
                ink(image, y, EDGE - 10, EDGE - 2);
                ink(image, y, EDGE + 1, EDGE + 4);
            }
            for (int k = 0; k < 2; k++) {
                int y0 = top + GAP + (k == 0 ? 7 : 21);
                for (int dy = -3; dy <= 3; dy++)
                    ink(image, y0 + dy, EDGE + (Math.abs(dy) < 3 ? 15 : 16), EDGE + (Math.abs(dy) < 3 ? 21 : 20));
                // Connect the dot to one nearby staff line without erasing its darker core.
                for (int dy = -6; dy <= 0; dy++) ink(image, y0 + dy, EDGE + 18, EDGE + 18);
            }
        }
        var before = new MeasureRegion(40f / W, (EDGE - 7f) / W, 70f / H, 425f / H);
        var after = new MeasureRegion((EDGE + 8f) / W, 550f / W, 70f / H, 425f / H);
        var measures = List.of(before, after);
        assertTrue(PrintedRepeatGlyphs.detect(image, W, H, staffs, measures).isEmpty());
        var marks = PrintedRepeatGlyphs.detect(image, image.clone(), W, H, staffs, measures);
        assertEquals(1, marks.size());
        assertEquals(1, marks.get(0).boundary());
        assertFalse(marks.get(0).outgoing());
        assertEquals(marks, PrintedRepeatGlyphs.detect(image, image, W, H, staffs, measures));
        assertTrue(PrintedRepeatGlyphs.detect(image, image, W, H, List.of(staffs.get(0)), measures).isEmpty());
        byte[] clipped = image.clone();
        for (int row = 0; row < 2; row++) {
            for (int y = TOP[row] + 31; y <= TOP[row] + 39; y++)
                Arrays.fill(clipped, y * W + EDGE + 12, y * W + EDGE + 24, (byte) 255);
        }
        assertTrue(PrintedRepeatGlyphs.detect(image, clipped, W, H, staffs, measures).isEmpty());
    }

    private static void ink(byte[] image, int y, int from, int to) {
        Arrays.fill(image, y * W + from, y * W + to + 1, (byte) 35);
    }
}
