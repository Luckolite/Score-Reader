// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.Arrays;
import org.junit.Test;
import static org.junit.Assert.*;

public class DividedPedalInkTest {
    @Test public void separateCounterAndUprightAreBothRequired() {
        int w = 200, h = 180, x = 110, y = 100;
        byte[] g = new byte[w*h];
        Arrays.fill(g, (byte)255);
        for (int j = -9; j <= 9; j++)
            for (int dx = -13; dx <= 13; dx++)
                if (Math.abs(dx) > 7 || Math.abs(j) > 6) g[(y+j)*w+x+dx] = 0;
        assertTrue(DividedPedalInk.hollow(g,w,h,x,y,20));
        assertEquals(-1, DividedPedalInk.adjacentHalf(g,w,h,150,y,20,80));
        for (int j = 0; j < 60; j++) g[(y-j)*w+x+12] = 0;
        int found = DividedPedalInk.adjacentHalf(g,w,h,150,y,20,80);
        assertTrue(Math.abs(found-x) < 6);
        assertEquals(-1, DividedPedalInk.adjacentHalf(g,w,h,150,y,20,120));
        for (int j = -9; j <= 9; j++)
            Arrays.fill(g, (y+j)*w+x-10, (y+j)*w+x+11, (byte)0);
        assertEquals(-1, DividedPedalInk.adjacentHalf(g,w,h,150,y,20,80));
    }
}
