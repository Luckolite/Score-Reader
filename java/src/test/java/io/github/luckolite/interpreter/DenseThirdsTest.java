// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.Arrays;
import java.util.List;
import org.junit.Test;
import static org.junit.Assert.*;

public class DenseThirdsTest {
    private static List<?> split(boolean shaft, boolean hollow) throws Exception {
        int w = 220, h = 200;
        byte[] gray = new byte[w*h], labels = new byte[w*h];
        Arrays.fill(gray, (byte) 255);
        int area = 0;
        for (int y = 70; y <= 120; y++) {
            int row = (y - 70) % 17;
            int radius = 10 - Math.max(0, Math.abs(row - 8) - 4);
            for (int x = 100 - radius; x <= 100 + radius; x++) {
                labels[y*w + x] = OmrMeasurePostProcessor.NOTEHEAD;
                if (!(hollow && Math.abs(x - 100) <= 4 && Math.abs(y - 95) <= 4))
                    gray[y*w + x] = 0;
                area++;
            }
        }
        if (shaft) for (int y = 78; y <= 170; y++) gray[y*w + 90] = 0;
        var type = Class.forName(OmrScoreInterpreter.class.getName() + "$Component");
        var constructor = type.getDeclaredConstructors()[0];
        constructor.setAccessible(true);
        var stack = constructor.newInstance(area, 90, 110, 70, 120, 100f, 95f);
        var method = StackedHeadSplitting.class.getDeclaredMethod("splitDenseThirds", byte[].class,
                byte[].class, int.class, int.class, type, float.class, ExactComponentMembers.Split.class);
        method.setAccessible(true);
        return (List<?>) method.invoke(null, labels, gray, w, h, stack, 15.5f, null);
    }

    @Test public void weakValleysRequireACommonShaftAndThreeFilledCores() throws Exception {
        assertEquals(3, split(true, false).size());
        assertTrue(split(false, false).isEmpty());
        assertTrue(split(true, true).isEmpty());
    }
}
