// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.lang.reflect.Constructor;
import java.lang.reflect.Method;
import java.util.Arrays;
import org.junit.Test;
import static org.junit.Assert.*;

/** Exact complete ledger rails with a shaft that finishes just before the true staff. */
public final class NearBoundaryStemmedLedgerOwnershipTest {
    private static final int WIDTH = 260, HEIGHT = 280, X = 120;
    private static final Constructor<?> HEAD;
    private static final Method EVIDENCE;
    static {
        try {
            Class<?> component = Class.forName(OmrScoreInterpreter.class.getName() + "$Component");
            HEAD = component.getDeclaredConstructors()[0];
            HEAD.setAccessible(true);
            EVIDENCE = OmrScoreInterpreter.class.getDeclaredMethod("nearBoundaryStemmedLedgerEvidence",
                    byte[].class, int.class, int.class, component, float.class, float.class,
                    int.class, float.class, float.class);
            EVIDENCE.setAccessible(true);
        } catch (ReflectiveOperationException e) { throw new ExceptionInInitializerError(e); }
    }

    private static boolean evidence(int direction, float endpoint, boolean missingRule,
            boolean opposingShaft, boolean stemless, boolean hollow, boolean overlappingRails) throws Exception {
        float gap = 18, otherGap = 12;
        float edge = direction > 0 ? 76 : 208;
        int centerY = Math.round(edge + direction * 3.5f * gap);
        float otherEdge = centerY + direction * 12;
        int rx = Math.round(gap * .64f), ry = Math.round(gap * .42f);
        int halfRule = rx + Math.round(gap * .36f);
        byte[] gray = new byte[WIDTH * HEIGHT];
        Arrays.fill(gray, (byte)255);
        for (int i = 1; i <= 3; i++) {
            if (missingRule && i == 2) continue;
            int y = Math.round(edge + direction * i * gap);
            for (int x = X - halfRule; x <= X + halfRule; x++) gray[y * WIDTH + x] = 0;
        }
        if (overlappingRails) {
            for (int x = X - halfRule; x <= X + halfRule; x++) gray[centerY * WIDTH + x] = 0;
        }
        int area = 0;
        for (int dy = -ry; dy <= ry; dy++)
            for (int dx = -rx; dx <= rx; dx++) {
                double radius = dx * dx / (double)(rx * rx) + dy * dy / (double)(ry * ry);
                if (radius <= 1) {
                    area++;
                    if (!hollow || radius >= .45) gray[(centerY + dy) * WIDTH + X + dx] = 0;
                }
            }
        if (!stemless) {
            int d = opposingShaft ? -direction : direction;
            int shaft = X + d * (rx - 1);
            int tip = opposingShaft ? centerY + direction * Math.round(gap * 3.3f)
                    : Math.round(edge + direction * endpoint * gap);
            for (int y = Math.min(centerY, tip); y <= Math.max(centerY, tip); y++) {
                gray[y * WIDTH + shaft] = 0;
                gray[y * WIDTH + shaft + 1] = 0;
            }
        }
        Object head = HEAD.newInstance(area, X - rx, X + rx, centerY - ry, centerY + ry, (float)X, (float)centerY);
        return (Boolean)EVIDENCE.invoke(null, gray, WIDTH, HEIGHT, head, edge, gap, direction, otherEdge, otherGap);
    }

    @Test public void requiresIndependentCompleteRailsAndNearBoundaryShaft() throws Exception {
        for (int direction : new int[]{-1, 1}) {
            assertTrue(evidence(direction, .2f, false, false, false, false, false));
            assertFalse(evidence(direction, .65f, false, false, false, false, false));
            assertFalse(evidence(direction, .2f, true, false, false, false, false));
            assertFalse(evidence(direction, .2f, false, true, false, false, false));
            assertFalse(evidence(direction, .2f, false, false, true, false, false));
            assertFalse(evidence(direction, .2f, false, false, false, true, false));
            assertFalse(evidence(direction, .2f, false, false, false, false, true));
        }
    }
}
