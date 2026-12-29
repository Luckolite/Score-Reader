// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.Arrays;
import java.util.List;
import org.junit.Test;
import static org.junit.Assert.assertEquals;

public class DenseBarConnectionTest {
    @SuppressWarnings("unchecked")
    private static List<OmrMeasurePostProcessor.SystemRun> rows(int connections) throws Exception {
        int width = 600, height = 200;
        byte[] gray = new byte[width * height];
        Arrays.fill(gray, (byte) 255);
        // Supply established row geometry with the adjacent thin rails hidden by dense ink.
        var upper = new OmrMeasurePostProcessor.StaffRun(20, 60, 10f, 0, 599, List.of(0, 180, 400, 599), 0);
        var lower = new OmrMeasurePostProcessor.StaffRun(115, 155, 10f, 0, 599, List.of(0, 181, 400, 560, 599), 0);
        for (int x : new int[] {180, 400}) {
            for (int y = 20; y <= 155; y++) {
                if (y <= 60 || y >= 115 || connections > 0) gray[y * width + x] = 0;
            }
            connections--;
        }
        var merge = OmrMeasurePostProcessor.class.getDeclaredMethod(
                "mergeAlignedStaffs", List.class, byte[].class, int.class, int.class);
        merge.setAccessible(true);
        return (List<OmrMeasurePostProcessor.SystemRun>) merge.invoke(null, List.of(upper, lower), gray, width, height);
    }

    @Test public void twoContinuousCutsJoinDenseRowsWithoutTheUnsharedCropStem() throws Exception {
        var result = rows(2);
        assertEquals(1, result.size());
        assertEquals(4, result.get(0).boundaries.size());
    }

    @Test public void matchingColumnsAndOneLongStemDoNotJoinRows() throws Exception {
        assertEquals(2, rows(0).size());
        assertEquals(2, rows(1).size());
    }
}
