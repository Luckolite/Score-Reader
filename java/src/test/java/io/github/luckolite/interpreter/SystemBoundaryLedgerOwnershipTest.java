// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.lang.reflect.Constructor;
import java.lang.reflect.Method;
import java.util.Arrays;
import org.junit.Test;
import static org.junit.Assert.*;

/** Isolated ledger geometry near the boundary of two independent printed systems. */
public final class SystemBoundaryLedgerOwnershipTest {
    private static final int WIDTH = 260, HEIGHT = 280, X = 120;
    private static final Constructor<?> HEAD;
    private static final Method EVIDENCE;
    static {
        try {
            Class<?> component = Class.forName(OmrScoreInterpreter.class.getName() + "$Component");
            HEAD = component.getDeclaredConstructors()[0];
            HEAD.setAccessible(true);
            EVIDENCE = OmrScoreInterpreter.class.getDeclaredMethod("systemBoundaryLedgerEvidence",
                    byte[].class, int.class, int.class, component, float.class, float.class,
                    int.class, float.class, float.class);
            EVIDENCE.setAccessible(true);
        } catch (ReflectiveOperationException e) { throw new ExceptionInInitializerError(e); }
    }

    private static boolean evidence(int direction, int stemMode, boolean hollow, boolean missingRule,
            boolean oppositeRule, boolean shiftedHead, boolean crossBoundary) throws Exception {
        float gap = 12, otherGap = 18;
        float edge = direction > 0 ? 90 : 220;
        int centerY = Math.round(edge + direction * 3 * gap) + (shiftedHead ? 2 : 0);
        float otherEdge = centerY + direction * 28;
        int rx = Math.round(gap * .64f), ry = Math.round(gap * .42f);
        int halfRule = rx + Math.round(gap * .36f), oppositeHalfRule = rx + Math.round(otherGap * .36f);
        byte[] gray = new byte[WIDTH * HEIGHT];
        Arrays.fill(gray, (byte)255);
        for (int i = 1; i <= 3; i++) {
            if (missingRule && i == 2) continue;
            int y = Math.round(edge + direction * i * gap);
            for (int x = X - halfRule; x <= X + halfRule; x++) gray[y * WIDTH + x] = 0;
        }
        if (oppositeRule) {
            int y = Math.round(otherEdge - direction * otherGap);
            for (int x = X - oppositeHalfRule; x <= X + oppositeHalfRule; x++) gray[y * WIDTH + x] = 0;
        }
        int area = 0;
        for (int dy = -ry; dy <= ry; dy++)
            for (int dx = -rx; dx <= rx; dx++) {
                double radius = dx * dx / (double)(rx * rx) + dy * dy / (double)(ry * ry);
                if (radius <= 1) {
                    area++;
                    if (!hollow || radius >= .4) gray[(centerY + dy) * WIDTH + X + dx] = 0;
                }
            }
        if (stemMode != 0) {
            int d = direction * stemMode;
            int shaft = X + d * (rx - 1);
            int tip = crossBoundary ? Math.round(otherEdge + direction * 10)
                    : centerY - d * Math.round(gap * 1.7f);
            for (int y = Math.min(centerY, tip); y <= Math.max(centerY, tip); y++) {
                gray[y * WIDTH + shaft] = 0;
                gray[y * WIDTH + shaft + 1] = 0;
            }
        }
        Object head = HEAD.newInstance(area, X - rx, X + rx, centerY - ry, centerY + ry, (float)X, (float)centerY);
        return (Boolean)EVIDENCE.invoke(null, gray, WIDTH, HEIGHT, head, edge, gap, direction, otherEdge, otherGap);
    }

    @Test public void acceptsIndependentCompleteSeriesWithBothShortStemOrientationsOrHollowOval() throws Exception {
        for (int direction : new int[]{-1, 1}) {
            assertTrue(evidence(direction, 1, false, false, false, false, false));
            assertTrue(evidence(direction, -1, false, false, false, false, false));
            assertTrue(evidence(direction, 0, true, false, false, false, false));
            assertFalse(evidence(direction, 1, false, true, false, false, false));
            assertFalse(evidence(direction, 1, false, false, true, false, false));
            assertFalse(evidence(direction, 1, false, false, false, true, false));
            assertFalse(evidence(direction, -1, false, false, false, false, true));
            assertFalse(evidence(direction, 0, false, false, false, false, false));
        }
    }
}
