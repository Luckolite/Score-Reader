// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import static org.junit.Assert.*;
import java.util.Arrays;
import java.util.List;
import org.junit.Test;

public final class CameraEdgeConnectorTest {
    private static boolean joined(boolean right, int lines, boolean semantic, boolean divider,
            boolean shortRow, boolean withPlanes) throws Exception {
        return joined(right, lines, semantic, divider, shortRow, withPlanes, 10);
    }

    private static boolean joined(boolean right, int lines, boolean semantic, boolean divider,
            boolean shortRow, boolean withPlanes, int margin) throws Exception {
        int width = 1152, height = 390, gap = 14, upper = 60, lower = 221;
        int left = 13, end = shortRow ? 440 : width - 14, edge = right ? end : left;
        byte[] gray = new byte[width * height];
        byte[] source = new byte[gray.length], labels = new byte[gray.length];
        Arrays.fill(gray, (byte) 255);
        Arrays.fill(source, (byte) 255);
        for (int top : new int[] {upper, lower}) {
            for (int i = 0; i < 5; i++) {
                int p = (top + i * gap) * width;
                // A corrected-plane artifact extends all five lines up to the vertical mark.
                Arrays.fill(gray, p + left, p + end + 1, (byte) 0);
                int first = right ? left : left + margin * gap, last = right ? end - margin * gap : end;
                Arrays.fill(labels, p + first, p + last + 1, OmrMeasurePostProcessor.STAFF);
                Arrays.fill(source, p + first, p + last + 1, (byte) 0);
                if (Math.abs(i - 2) * 2 < lines) {
                    int a = right ? edge - 3 * gap : edge, b = right ? edge : edge + 3 * gap;
                    Arrays.fill(source, p + a, p + b + 1, (byte) 0);
                    if (semantic) Arrays.fill(labels, p + a, p + b + 1, OmrMeasurePostProcessor.STAFF);
                }
            }
        }
        for (int y = upper; y <= lower + 4 * gap; y++) {
            source[y * width + edge] = gray[y * width + edge] = 0;
            if (divider) source[y * width + 317] = gray[y * width + 317] = 0;
        }
        var type = OmrMeasurePostProcessor.class;
        var row = Class.forName(type.getName() + "$StaffRun");
        var system = Class.forName(type.getName() + "$SystemRun");
        var staff = row.getDeclaredConstructor(int.class, int.class, float.class,
                int.class, int.class, List.class, float.class);
        staff.setAccessible(true);
        var ctor = system.getDeclaredConstructor(row);
        ctor.setAccessible(true);
        var bars = List.of(left, 317, end);
        var above = staff.newInstance(upper, upper + 4 * gap, (float) gap, left, end, bars, 0f);
        var below = staff.newInstance(lower, lower + 4 * gap, (float) gap, left, end, bars, 0f);
        var method = type.getDeclaredMethod("connectedByVerticalRule", byte[].class, int.class,
                int.class, system, row, float.class, boolean.class, byte[].class, byte[].class);
        method.setAccessible(true);
        return (boolean) method.invoke(null, gray, width, height, ctor.newInstance(above), below,
                (float) gap, false, withPlanes ? labels : null, withPlanes ? source : null);
    }

    @Test public void correctedMarginAloneDoesNotConnectTwoLongRows() throws Exception {
        for (boolean right : new boolean[] {false, true}) {
            assertTrue(joined(right, 0, false, false, false, false));
            assertFalse(joined(right, 0, false, false, false, true));
        }
    }

    @Test public void shortenedPrintedRulesAndSparsePercussionStillTouchTheDivider() throws Exception {
        for (boolean right : new boolean[] {false, true})
            for (int lines : new int[] {1, 3, 5})
                for (boolean semantic : new boolean[] {false, true})
                    assertTrue(joined(right, lines, semantic, false, false, true));
    }

    @Test public void broadPhotographedMarginsCanOutlastTheOpeningClef() throws Exception {
        for (boolean right : new boolean[] {false, true}) {
            assertFalse(joined(right, 0, false, false, false, true, 23));
            assertTrue(joined(right, 1, false, false, false, true, 23));
        }
    }

    @Test public void shortRowsAndRealInteriorDividersRemainAvailable() throws Exception {
        assertTrue(joined(false, 0, false, false, true, true));
        assertTrue(joined(false, 0, false, true, false, true));
    }
}
