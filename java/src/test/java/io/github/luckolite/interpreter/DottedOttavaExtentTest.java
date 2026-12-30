// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import static org.junit.Assert.*;
import java.util.Arrays;
import org.junit.Test;

public class DottedOttavaExtentTest {
    private static final int W = 900, H = 180;
    private static final int GAP = 12;
    private static final OctaveMarkDetector.InkBox EIGHT = new OctaveMarkDetector.InkBox(30, 32, 41, 48, 0);
    private static byte[] blank() {
        byte[] data = new byte[W*H];
        Arrays.fill(data, (byte) 255);
        return data;
    }

    private static void box(byte[] data, int x, int y, int width, int height) {
        for (int row = y; row < y + height; row++)
            Arrays.fill(data, row*W + x, row*W + x + width, (byte) 0);
    }

    private static byte[] eight() {
        byte[] data = blank();
        box(data, 30, 32, 3, 17);
        box(data, 39, 32, 3, 17);
        for (int y : new int[]{32,39,46}) box(data, 30, y, 12, 3);
        return data;
    }

    @Test public void compactReturnNeedsBothImagesAndBothDescendingDots() {
        byte[] data = eight();
        for (int i = 0; i < 5; i++) box(data, 46 + i*7, 39, 3, 3);
        box(data, 74, 46, 3, 3);
        var incomplete = data.clone();
        box(data, 74, 53, 3, 3);
        assertEquals(76, OctaveMarkDetector.measuredDots(data, data.clone(), W,H,EIGHT,GAP), 1);
        assertEquals(-1, OctaveMarkDetector.measuredDots(data, incomplete, W,H,EIGHT,GAP), 0);
        assertEquals(-1, OctaveMarkDetector.measuredDots(data, null, W,H,EIGHT,GAP), 0);
    }

    @Test public void continuousRuleIsNotAnOpenDottedExtension() {
        var data = eight();
        for (int i = 0; i < 90; i++) box(data, 46 + i*7, 39, 3, 3);
        assertEquals(670, OctaveMarkDetector.measuredDots(data, data.clone(), W,H,EIGHT,GAP), 1);
        box(data, 46, 39, 628, 3);
        assertEquals(-1, OctaveMarkDetector.measuredDots(data, data.clone(), W,H,EIGHT,GAP), 0);
    }

    @Test public void recoverLeadingDotsBehindFingeringOnlyWhenTheReturnCloses() {
        var data = eight();
        for (int i = 0; i < 80; i++) box(data, 46 + i*7, 39, 3, 3);
        var staff = new PlayingTechniqueDetector.Staff(94, 142, GAP, 0, 2);
        assertNull(OctaveMarkDetector.closedLeadIn(data, data.clone(), W,H,staff,510,606));
        box(data, 599, 46, 3, 3);
        box(data, 599, 53, 3, 3);
        var mark = OctaveMarkDetector.closedLeadIn(data, data.clone(), W,H,staff,510,606);
        assertNotNull(mark);
        assertTrue(mark.left() < 46);
        assertEquals(601, mark.right(), 1);
        assertNull(OctaveMarkDetector.closedLeadIn(data, blank(), W,H,staff,510,606));
    }
}
