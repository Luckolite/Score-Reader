// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.Arrays;
import org.junit.Test;
import static org.junit.Assert.*;

public class CenteredWholeRestTest {
    @Test public void allThreeBlocksMustHangAtBarCenters() {
        byte[] ink = new byte[480*160];
        Arrays.fill(ink, (byte) 255);
        var a = new EnsembleRestInk.Raster(ink, 480, 160);
        var first = new MeasureRegion(0, 1/3f, 0, 1);
        var middle = new MeasureRegion(1/3f, 2/3f, 0, 1);
        var last = new MeasureRegion(2/3f, 1, 0, 1);
        for (int y = 48; y <= 112; y += 16) Arrays.fill(ink, 480*y, 480*y+480, (byte) 0);
        for (int x : new int[]{80,240,400}) {
            assertFalse(a.centeredRests(first, middle, last, 240, 80, 16));
            for (int y = 65; y <= 72; y++) Arrays.fill(ink, 480*y+x-10, 480*y+x+11, (byte) 0);
        }
        assertTrue(a.centeredRests(first, middle, last, 240, 80, 16));
        assertFalse(a.centeredRests(first, middle, last, 255, 80, 16));
    }
}
