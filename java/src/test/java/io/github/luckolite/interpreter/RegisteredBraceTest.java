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
}
