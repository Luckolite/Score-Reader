// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.lang.reflect.Constructor;
import java.lang.reflect.Method;
import java.util.Arrays;
import org.junit.Test;
import static org.junit.Assert.*;

/** Pale but locally contrasted complete ledgers are independent of the opposing staff. */
public final class FaintStemlessLedgerOwnershipTest {
    private static final int W = 260, H = 280, X = 120;
    private static final Constructor<?> HEAD;
    private static final Method EVIDENCE;
    static {
        try {
            Class<?> component = Class.forName(OmrScoreInterpreter.class.getName() + "$Component");
            HEAD = component.getDeclaredConstructors()[0];
            HEAD.setAccessible(true);
            EVIDENCE = OmrScoreInterpreter.class.getDeclaredMethod("stemlessDistantLedgerEvidence",
                    byte[].class, byte[].class, int.class, int.class, component, float.class,
                    float.class, int.class, float.class, float.class);
            EVIDENCE.setAccessible(true);
        } catch (ReflectiveOperationException e) { throw new ExceptionInInitializerError(e); }
    }

    private static boolean evidence(int direction, int tone, boolean semantic,
            boolean missing, boolean longRule, boolean open) throws Exception {
        float gap = 16, otherGap = 16, edge = direction > 0 ? 90 : 220;
        int y = Math.round(edge + direction * 3.5f * gap);
        float otherEdge = y + direction * 27.5f;
        int rx = 10, ry = 7, halfRule = rx + Math.round(gap * .36f);
        byte[] labels = new byte[W * H], gray = new byte[labels.length];
        Arrays.fill(gray, (byte)255);
        for (int i = 1; i <= 3; i++) {
            if (missing && i == 2) continue;
            int row = Math.round(edge + direction * i * gap);
            int half = longRule && i == 2 ? 45 : halfRule;
            for (int x = X - half; x <= X + half; x++) {
                gray[row * W + x] = (byte)tone;
                if (semantic) labels[row * W + x] = OmrMeasurePostProcessor.SYMBOL;
            }
        }
        int area = 0;
        for (int dy = -ry; dy <= ry; dy++)
            for (int dx = -rx; dx <= rx; dx++) {
                double r = dx * dx / (double)(rx * rx) + dy * dy / (double)(ry * ry);
                if (r > 1) continue;
                labels[(y + dy) * W + X + dx] = OmrMeasurePostProcessor.NOTEHEAD;
                if (r >= .45 && !(open && dy < 0 && Math.abs(dx) <= 3)) gray[(y + dy) * W + X + dx] = 0;
                area++;
            }
        Object head = HEAD.newInstance(area, X - rx, X + rx, y - ry, y + ry, (float)X, (float)y);
        return (Boolean) EVIDENCE.invoke(null, labels, gray, W, H, head, edge, gap, direction, otherEdge, otherGap);
    }

    @Test public void paleRulesRequireCompleteShortBilateralSemanticContrastAndClosedWholeHead() throws Exception {
        for (int direction : new int[]{-1, 1}) {
            for (int tone : new int[]{145, 165, 180, 195})
                assertTrue(evidence(direction, tone, true, false, false, false));
            assertFalse(evidence(direction, 235, true, false, false, false));
            assertFalse(evidence(direction, 195, false, false, false, false));
            assertFalse(evidence(direction, 195, true, true, false, false));
            assertFalse(evidence(direction, 195, true, false, true, false));
            assertFalse(evidence(direction, 195, true, false, false, true));
        }
    }
}
