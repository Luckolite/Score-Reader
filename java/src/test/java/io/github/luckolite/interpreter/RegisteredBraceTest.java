// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.Arrays;
import org.junit.Test;
import static org.junit.Assert.*;

public class RegisteredBraceTest {
    private static byte[] print(int mode, int shade, int scale) {
        int width = 260 * scale;
        byte[] drawing = new byte[width * 340 * scale];
        Arrays.fill(drawing, (byte) 250);
        for (int y = 20 * scale; y <= 308 * scale; y++) {
            double t = (y - 20 * scale) / (double) (288 * scale);
            int line = (int) Math.round((102 - 3 * t) * scale);
            if (mode != 1) Arrays.fill(drawing, y * width + line, y * width + line + 2 * scale, (byte) shade);
            if (mode == 2 && t > .48) continue;
            double side = Math.abs(t - .46);
            double bend = side < .14 ? side * 110 : side < .29 ? 15 - (side - .14) * 65 : 5 + (side - .29) * 52;
            if (mode == 3) bend = 4;
            if (mode == 4) bend = 4 + 10 * t;
            if (mode == 5 && side < .15) bend = 15;
            int x = line - (int) Math.round((38 - bend) * scale);
            Arrays.fill(drawing, y * width + x, y * width + x + 4 * scale, (byte) shade);
        }
        return drawing;
    }

    private static boolean sees(int left, int right, int scale) {
        return GrandStaffDynamics.registeredBrace(print(left, 204, scale), print(right, 110, scale),
                260 * scale, 340 * scale, 214 * scale, 20 * scale, 308 * scale, 16 * scale);
    }

    @Test public void twoFullContoursSupportAnOffsetWaist() {
        for (int s : new int[]{1, 2}) assertTrue(sees(0, 0, s));
    }

    @Test public void noJoiningRuleHalfBraceBracketDiagonalOrMissingCusp() {
        for (int s : new int[]{1, 2}) for (int mode = 1; mode <= 5; mode++) {
            assertFalse(sees(mode, 0, s));
            assertFalse(sees(0, mode, s));
            assertFalse(sees(mode, mode, s));
        }
    }

    @Test public void onePaleExposureStillNeedsContrastAndAnotherClearRule() {
        var faint = print(0, 213, 1);
        var clear = print(0, 206, 1);
        assertTrue(GrandStaffDynamics.registeredBrace(faint, clear, 260, 340, 214, 20, 308, 16));
        assertTrue(GrandStaffDynamics.registeredBrace(clear, faint, 260, 340, 214, 20, 308, 16));
        assertFalse(GrandStaffDynamics.registeredBrace(faint, faint.clone(), 260, 340, 214, 20, 308, 16));
        assertFalse(GrandStaffDynamics.registeredBrace(print(0, 221, 1), clear, 260, 340, 214, 20, 308, 16));
        assertFalse(GrandStaffDynamics.registeredBrace(print(3, 213, 1), clear, 260, 340, 214, 20, 308, 16));
    }

    private static byte[] nested(int w, int g, int shade, int mode) {
        byte[] page = new byte[w * (18 * g)];
        Arrays.fill(page, (byte) 248);
        for (int y = g; y < 17 * g; y++) {
            double t = (y - 2 * g) / (14.0 * g);
            int x = y * w + 3 * g + (int) Math.round(.19 * t * g);
            if (mode != 1) Arrays.fill(page, x - g, x - g / 4, (byte) shade);
            if (mode != 2) Arrays.fill(page, x - g / 10, x + g / 10, (byte) shade);
            if (mode == 3 || mode == 4 && t > .51) continue;
            double distance = Math.abs(t - (mode == 5 ? .3 : .48));
            double curl = mode == 6 ? 0 : Math.max(0, 1 - Math.pow(distance / .064, .62));
            int edge = x + (int) Math.round(g * (.86 - .8 * curl));
            Arrays.fill(page, edge, edge + g / 2, (byte) shade);
        }
        return page;
    }

    @Test public void narrowInnerBraceNeedsBothStrokesAndACommonCusp() {
        for (int gap : new int[]{10, 16, 24}) {
            int w = gap * 12;
            var raw = nested(w, gap, 104, 0);
            for (int mode = 0; mode <= 6; mode++) {
                var paper = nested(w, gap, 30, mode);
                assertEquals(mode == 0, GrandStaffDynamics.registeredBrace(raw, paper,
                        w, 18 * gap, 10 * gap, 2 * gap, 16 * gap, gap));
                assertEquals(mode == 0, GrandStaffDynamics.registeredBrace(paper, paper.clone(),
                        w, 18 * gap, 10 * gap, 2 * gap, 16 * gap, gap));
            }
        }
    }
}
