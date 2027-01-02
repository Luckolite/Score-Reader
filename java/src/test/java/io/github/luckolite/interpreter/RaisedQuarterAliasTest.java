// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import org.junit.Test;
import static org.junit.Assert.*;

public final class RaisedQuarterAliasTest {
    private static final int W = 180, H = 240;
    private static byte[] turn(boolean stem) {
        var gray = new byte[W * H];
        Arrays.fill(gray, (byte) 255);
        for (int y = 80; y <= 160; y += 20) Arrays.fill(gray, W * y + 12, W * y + 168, (byte) 0);
        int[][] points = {{88, 47}, {93, 54}, {95, 65}, {86, 73}, {91, 86}, {80, 91}, {84, 106}};
        for (int i = 1; i < points.length; i++) {
            var a = points[i - 1];
            var b = points[i];
            for (int y = a[1]; y <= b[1]; y++) {
                int x = a[0] + Math.round((b[0] - a[0]) * (float) (y - a[1]) / (b[1] - a[1]));
                Arrays.fill(gray, y * W + x - 3, y * W + x + 4, (byte) 0);
            }
        }
        if (stem) for (int y = 32; y <= 93; y++) Arrays.fill(gray, W * y + 94, W * y + 97, (byte) 0);
        return gray;
    }

    private static boolean retained(byte[] gray, byte[] raw, boolean pair) throws Exception {
        var outer = OmrScoreInterpreter.class;
        var hc = Class.forName(outer.getName() + "$Component").getDeclaredConstructors()[0];
        hc.setAccessible(true);
        var sc = Class.forName(outer.getName() + "$Staff").getDeclaredConstructors()[0];
        sc.setAccessible(true);
        var heads = new ArrayList<>();
        if (pair) heads.add(hc.newInstance(34, 89, 94, 69, 77, 91f, 73f));
        var lower = hc.newInstance(108, 85, 95, 83, 101, 90f, 92f);
        heads.add(lower);
        var method = StaffHeadAssignment.class.getDeclaredMethod("removeRestHeadAliases",
                List.class, List.class, byte[].class, byte[].class, int.class, int.class);
        method.setAccessible(true);
        method.invoke(null, heads, List.of(sc.newInstance(80f, 152f, 18f)), gray, raw, W, H);
        return heads.contains(lower);
    }

    @Test public void bothTipsAndBothImagesMustSupportThePrintedTurn() throws Exception {
        assertFalse(retained(turn(false), turn(false), true));
        assertTrue(retained(turn(false), turn(false), false));
        byte[] blank = new byte[W * H];
        Arrays.fill(blank, (byte) 255);
        assertTrue(retained(turn(false), blank, true));
        assertTrue(retained(turn(true), turn(true), true));
    }
}
