// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import static org.junit.Assert.*;
import java.util.Arrays;
import java.util.List;
import org.junit.Test;

public class LowerSecondDyadTest {
    private static List<?> split(boolean extendedStem, boolean filled) throws Exception {
        int w = 240, h = 220;
        byte[] gray = new byte[w * h], labels = new byte[w * h];
        Arrays.fill(gray, (byte) 255);
        for (int[] center : new int[][]{{121,90}, {121,106}, {101,115}}) {
            for (int dy = -9; dy <= 9; dy++) for (int dx = -11; dx <= 11; dx++) {
                double r = dx * dx / 121d + dy * dy / 81d;
                int at = (center[1] + dy) * w + center[0] + dx;
                if (r > 1) continue;
                labels[at] = OmrMeasurePostProcessor.NOTEHEAD;
                if (filled || r > .55) gray[at] = 0;
            }
        }
        for (int y = 90; y < (extendedStem ? 151 : 120); y++) gray[y*w + 111] = 0;
        var type = Class.forName(OmrScoreInterpreter.class.getName() + "$Component");
        var constructor = type.getDeclaredConstructors()[0];
        constructor.setAccessible(true);
        var stack = constructor.newInstance(840, 90, 132, 81, 124, 114f, 104f);
        var staff = new OmrScoreInterpreter.Staff(68,132,16);
        staff.count = 2;
        var method = StackedHeadSplitting.class.getDeclaredMethod("splitLowerSecondDyad", byte[].class,
                byte[].class, int.class, int.class, type, staff.getClass());
        method.setAccessible(true);
        return (List<?>) method.invoke(null, labels, gray, w, h, stack, staff);
    }

    @Test public void requireAThirdWithASecondAcrossTheDownstem() throws Exception {
        assertEquals(3, split(true, true).size());
        assertTrue(split(false, true).isEmpty());
        assertTrue(split(true, false).isEmpty());
    }
}
