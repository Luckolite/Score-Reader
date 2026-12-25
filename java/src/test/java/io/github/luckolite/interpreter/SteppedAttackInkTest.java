// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.Arrays;
import java.util.List;
import org.junit.Test;
import static org.junit.Assert.*;

public class SteppedAttackInkTest {
    private static final int W = 300, H = 210;
    private final byte[] gray = new byte[W * H], labels = new byte[W * H];

    private static Object component(int area, int l, int r, int t, int b) throws Exception {
        var type = Class.forName(OmrScoreInterpreter.class.getName() + "$Component");
        var c = type.getDeclaredConstructors()[0];
        c.setAccessible(true);
        return c.newInstance(area, l, r, t, b, (l + r) / 2f, (t + b) / 2f);
    }

    private Object group(int x, int stems) throws Exception {
        for (int i = 0; i < 3; i++) {
            int left = x + 20 * i, top = 50 + 10 * i;
            for (int y = top; y < top + 20; y++) {
                Arrays.fill(labels, y * W + left, y * W + left + 20, OmrMeasurePostProcessor.NOTEHEAD);
                Arrays.fill(gray, y * W + left, y * W + left + 20, (byte) 30);
            }
            if (i < stems)
                for (int y = top + 20; y < top + 58; y++) gray[y * W + left] = 30;
        }
        return component(1200, x, x + 59, 50, 89);
    }

    @Test public void touchingNotesNeedSeparateShaftsAndASecondGroup() throws Exception {
        Arrays.fill(gray, (byte) 240);
        var method = OmrScoreInterpreter.class.getDeclaredMethod("repeatedStepGroups", List.class,
                OmrScoreInterpreter.Staff.class, byte[].class, byte[].class, int.class, int.class);
        method.setAccessible(true);
        var staff = new OmrScoreInterpreter.Staff(50, 130, 20);
        var first = group(40, 3);
        assertFalse((boolean) method.invoke(null, List.of(first), staff, labels, gray, W, H));
        assertFalse((boolean) method.invoke(null, List.of(first, group(150, 1)), staff, labels, gray, W, H));
        assertTrue((boolean) method.invoke(null, List.of(first, group(150, 3)), staff, labels, gray, W, H));
    }

    private boolean masked(int rails, boolean owners) throws Exception {
        Arrays.fill(gray, (byte) 240);
        for (int x = 50; x < 220; x++)
            for (int rail = 0; rail < rails; rail++) {
                int y = 100 + 20 * rail - Math.round((x - 130) * .4f);
                for (int v = y - 5; v <= y + 5; v++) gray[v * W + x] = 35;
            }
        Object island = component(128, 124, 136, 114, 126);
        var method = OmrScoreInterpreter.class.getDeclaredMethod("tripleBeamIsland", island.getClass(),
                float.class, List.class, byte[].class, int.class, int.class);
        method.setAccessible(true);
        var heads = owners ? List.of(component(330, 69, 89, 65, 85), component(330, 128, 148, 40, 60),
                component(330, 188, 208, 16, 36), island) : List.of(island);
        return (boolean) method.invoke(null, island, 20f, heads, gray, W, H);
    }

    @Test public void requireThreeContinuousRailsAndTheirOwners() throws Exception {
        assertFalse(masked(2, true));
        assertFalse(masked(3, false));
        assertTrue(masked(3, true));
    }
}
