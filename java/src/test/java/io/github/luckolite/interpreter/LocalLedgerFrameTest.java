// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.lang.reflect.*;
import java.util.*;
import org.junit.Test;
import static org.junit.Assert.*;

/** Local staff frames and opposing stem evidence on original synthetic rows. */
public class LocalLedgerFrameTest {
    private static final int W = 400, H = 420;

    private static Object construct(String name, Object... args) throws Exception {
        var c =
                Class.forName(OmrScoreInterpreter.class.getName() + "$" + name)
                        .getDeclaredConstructors()[0];
        c.setAccessible(true);
        return c.newInstance(args);
    }

    private static Object call(String name, Object... args) throws Exception {
        for (var m : StaffHeadAssignment.class.getDeclaredMethods())
            if (m.getName().equals(name) && m.getParameterCount() == args.length) {
                m.setAccessible(true);
                return m.invoke(null, args);
            }
        throw new NoSuchMethodException(name);
    }

    @Test
    public void displacedStaffWithTwoShortRules() throws Exception {
        for (int sign : new int[] {1, -1}) {
            check(sign, 2, 45, true);
            check(sign, 1, 45, false);
            check(sign, 2, 65, false);
            check(sign, 0, 45, false);
        }
    }

    private static void check(int sign, int ledgers, int reach, boolean retain) throws Exception {
        byte[] labels = new byte[W * H], gray = new byte[W * H];
        Arrays.fill(gray, (byte) 255);
        Object upper = construct("Staff", 83f, 155f, 18f);
        Object lower = construct("Staff", 265f, 337f, 18f);
        for (var staff : List.of(upper, lower)) {
            var count = staff.getClass().getDeclaredField("count");
            count.setAccessible(true);
            count.set(staff, 2);
        }
        var index = lower.getClass().getDeclaredField("index");
        index.setAccessible(true);
        index.set(lower, 1);
        int y = 210 - sign * 5;
        Object head = construct("Component", 220, 169, 191, y - 9, y + 9, 180f, (float) y);
        for (int side : new int[] {1, -1})
            for (int line = 0; line < 5; line++)
                for (int x = 20; x < 380; x++)
                    gray[(210 - side * (50 + 18 * line)) * W + x] = 0;
        for (int line = 1; line <= ledgers; line++)
            for (int x = 165; x <= 195; x++) gray[(y - sign * (45 - 18 * line)) * W + x] = 0;
        for (int dy = -9; dy <= 9; dy++)
            for (int dx = -11; dx <= 11; dx++)
                if (dx * dx / 121f + dy * dy / 81f <= 1) {
                    int p = (y + dy) * W + 180 + dx;
                    gray[p] = 0;
                    labels[p] = 2;
                }
        for (int i = 0; i <= reach; i++) {
            int p = (y + i * sign) * W + 180 - sign * 11;
            gray[p] = 0;
            labels[p] = 1;
        }
        assertSame("direction " + sign + " ledgers " + ledgers + " reach " + reach,
                retain == (sign > 0) ? upper : lower,
                call("staffForHead", labels, gray, W, H, List.of(upper, lower), head));
    }
}
