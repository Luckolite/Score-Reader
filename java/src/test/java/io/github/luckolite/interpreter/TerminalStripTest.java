// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.Arrays;
import org.junit.Test;
import static org.junit.Assert.*;

public class TerminalStripTest {
    @Test public void singleRasterRequiresTwoShaftsAndAnUnbrokenBeam() {
        int w = 220, h = 160, x = 110, y = 80;
        for (int side : new int[]{-1, 1}) for (int dir : new int[]{-1, 1}) {
            byte[] g = new byte[w*h];
            Arrays.fill(g, (byte)255);
            for (int dx = -10; dx <= 50; dx++)
                for (int dy = -7; dy <= 7; dy++) g[(y+dy)*w+x+side*dx] = 0;
            for (int dy = 0; dy <= 48; dy++) g[(y+dir*dy)*w+x-side*10] = 0;
            assertFalse(BeamStripEvidence.strip(g,g,w,h,x,y,20));
            for (int dy = 0; dy <= 48; dy++) g[(y+dir*dy)*w+x+side*50] = 0;
            assertTrue(BeamStripEvidence.strip(g,g,w,h,x,y,20));
            g[y*w+x+side*31] = (byte)255;
            assertFalse(BeamStripEvidence.strip(g,g,w,h,x,y,20));
        }
    }
}
