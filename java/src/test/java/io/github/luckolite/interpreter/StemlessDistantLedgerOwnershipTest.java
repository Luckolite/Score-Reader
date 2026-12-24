// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.lang.reflect.Constructor;
import java.lang.reflect.Method;
import java.util.Arrays;
import org.junit.Test;
import static org.junit.Assert.*;

/** Printed short ledger series and a genuine closed note oval establish independent staff ownership. */
public final class StemlessDistantLedgerOwnershipTest {
    private static final int WIDTH = 260, HEIGHT = 280, X = 120;
    private static final Constructor<?> HEAD;
    private static final Method EVIDENCE;
    static {
        try {
            Class<?> component = Class.forName(OmrScoreInterpreter.class.getName() + "$Component");
            HEAD = component.getDeclaredConstructors()[0];
            HEAD.setAccessible(true);
            EVIDENCE = OmrScoreInterpreter.class.getDeclaredMethod("stemlessDistantLedgerEvidence",
                    byte[].class, int.class, int.class, component, float.class, float.class,
                    int.class, float.class, float.class);
            EVIDENCE.setAccessible(true);
        } catch (ReflectiveOperationException e) { throw new ExceptionInInitializerError(e); }
    }

    private static boolean evidence(int direction, boolean missingRule, boolean fillOval,
            boolean attachedShaft, boolean alternatePhase, boolean openContour) throws Exception {
        float gap = 16, otherGap = 16;
        float edge = direction > 0 ? 90 : 220;
        float distance = 3 * gap;
        int centerY = Math.round(edge + direction * distance);
        // Competing staff has a distinct half-space phase and is nearer the head.
        float otherEdge = centerY + direction * (alternatePhase ? 24 : 27.5f);
        int rx = Math.round(gap * .64f), ry = Math.round(gap * .42f);
        int halfRule = rx + Math.round(gap * .36f);
        byte[] gray = new byte[WIDTH * HEIGHT];
        Arrays.fill(gray, (byte)255);
        for (int i = 1; i <= 3; i++) {
            if (missingRule && i == 2) continue;
            int y = Math.round(edge + direction * i * gap);
            for (int x = X - halfRule; x <= X + halfRule; x++) gray[y * WIDTH + x] = 0;
        }
        int area = 0;
        for (int dy = -ry; dy <= ry; dy++)
            for (int dx = -rx; dx <= rx; dx++) {
                double radius = dx * dx / (double)(rx * rx) + dy * dy / (double)(ry * ry);
                if (radius <= 1) {
                    area++;
                    if ((fillOval || radius >= .45) && !(openContour && dy < 0 && Math.abs(dx) <= 3))
                        gray[(centerY + dy) * WIDTH + X + dx] = 0;
                }
            }
        if (attachedShaft) {
            for (int y = centerY - 30; y <= centerY; y++)
                for (int x = X + rx - 2; x <= X + rx; x++) gray[y * WIDTH + x] = 0;
        }
        Object head = HEAD.newInstance(area, X - rx, X + rx, centerY - ry, centerY + ry, (float)X, (float)centerY);
        return (Boolean)EVIDENCE.invoke(null, gray, WIDTH, HEIGHT, head, edge, gap, direction, otherEdge, otherGap);
    }

    @Test public void requiresClosedWholeHeadAndCompleteDistinctRailsInBothDirections() throws Exception {
        for (int direction : new int[]{-1, 1}) {
            assertTrue(evidence(direction, false, false, false, false, false));
            assertFalse(evidence(direction, true, false, false, false, false));
            assertFalse(evidence(direction, false, true, false, false, false));
            assertFalse(evidence(direction, false, false, true, false, false));
            assertFalse(evidence(direction, false, false, false, true, false));
            assertFalse(evidence(direction, false, false, false, false, true));
        }
    }
}
