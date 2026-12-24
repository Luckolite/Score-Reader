// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.Arrays;
import org.junit.Test;
import static org.junit.Assert.*;

public class CrowdedSharpTest {
    @Test public void needsBothExtendedSpinesAndCrossbars() {
        int w = 256, h = 200;
        byte[] g = new byte[w*h];
        Arrays.fill(g, (byte)255);
        for (int y : new int[]{90,110})
            for (int i=-2; i<=2; i++) Arrays.fill(g,(y+i)*w+86,(y+i)*w+104,(byte)0);
        for (int y=75; y<=125; y++) {
            if (y<=114) g[y*w+90]=0;
            if (y>=86) g[y*w+100]=0;
        }
        assertFalse(CrowdedSharp.printed(g,w,h,120,100,20));
        for (int y=75; y<=125; y++) {
            g[y*w+90]=0;
            g[y*w+100]=0;
        }
        assertTrue(CrowdedSharp.printed(g,w,h,120,100,20));
        for (int y=88; y<=92; y++) Arrays.fill(g,y*w+91,y*w+100,(byte)255);
        assertFalse(CrowdedSharp.printed(g,w,h,120,100,20));
    }
}
