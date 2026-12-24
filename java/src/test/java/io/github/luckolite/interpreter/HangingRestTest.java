// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.Arrays;
import org.junit.Test;
import static org.junit.Assert.*;

public class HangingRestTest {
    private final byte[] g = new byte[200*140];
    private final EnsembleRestInk.Raster raster = new EnsembleRestInk.Raster(g,200,140);

    public HangingRestTest() {
        Arrays.fill(g,(byte)255);
        for (int y=38; y<=102; y+=16) Arrays.fill(g,200*y,200*y+200,(byte)0);
    }

    @Test public void hangingInkReachesTheRuleAndLeavesWhiteBelow() {
        assertFalse(raster.hanging(100,58,70,16));
        for (int y=54; y<=62; y++) Arrays.fill(g,y*200+90,y*200+111,(byte)0);
        assertTrue(raster.hanging(100,58,70,16));
        assertFalse(raster.hanging(130,58,70,16));
    }

    @Test public void openHeadAndClippedMarkAbstain() {
        for (int y=50; y<=66; y++) {
            g[y*200+92]=g[y*200+108]=0;
            if (y<53 || y>63) Arrays.fill(g,y*200+92,y*200+109,(byte)0);
        }
        assertFalse(raster.hanging(100,58,70,16));
        assertFalse(raster.hanging(18,58,70,16));
    }
}
