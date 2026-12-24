// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import org.junit.Test;
import java.lang.reflect.Constructor;
import java.lang.reflect.Method;
import java.util.Arrays;
import java.util.List;
import static org.junit.Assert.assertSame;

/** Local raw contrast and semantic wings identify a single short pale printed ledger rule. */
public final class FadedReversedLedgerStaffOwnershipTest {
    private static final int WIDTH = 520, HEIGHT = 560, X = 320;
    private static final Constructor<?> HEAD;
    private static final Method OWNER;
    static {
        try {
            Class<?> component = Class.forName(OmrScoreInterpreter.class.getName() + "$Component");
            HEAD = component.getDeclaredConstructors()[0];
            HEAD.setAccessible(true);
            OWNER = OmrScoreInterpreter.class.getDeclaredMethod("staffForHead", byte[].class,
                    byte[].class, int.class, int.class, List.class, component);
            OWNER.setAccessible(true);
        } catch (ReflectiveOperationException failure) {
            throw new ExceptionInInitializerError(failure);
        }
    }

    private static final class Fixture {
        final byte[] labels = new byte[WIDTH * HEIGHT], gray = new byte[labels.length];
        final OmrScoreInterpreter.Staff upper, lower, own, other;
        final int direction, center, edge, otherEdge;
        final Object head;

        Fixture(boolean fromUpper, int tone, boolean semantic, boolean bothWings,
                boolean longRule, boolean competingLedger, boolean incompleteStaff) throws Exception {
            Arrays.fill(gray, (byte) 255);
            int upperGap = fromUpper ? 12 : 18, lowerGap = fromUpper ? 18 : 12;
            upper = new OmrScoreInterpreter.Staff(100, 100 + 4 * upperGap, upperGap);
            lower = new OmrScoreInterpreter.Staff(upper.bottom + 45, upper.bottom + 45 + 4 * lowerGap, lowerGap);
            upper.count = lower.count = 2;
            lower.index = 1;
            own = fromUpper ? upper : lower;
            other = fromUpper ? lower : upper;
            direction = fromUpper ? 1 : -1;
            edge = (int) (fromUpper ? own.bottom : own.top);
            otherEdge = (int) (fromUpper ? other.top : other.bottom);
            center = edge + direction * 18;
            drawStaff(own, incompleteStaff ? 2 : -1);
            drawStaff(other, -1);
            int reach = longRule ? 200 : 12;
            for (int x = X - reach; x <= X + reach; x++)
                if (bothWings || x <= X) ink(x, edge + direction * 12,
                        semantic ? 5 : 0, tone);
            if (competingLedger)
                for (int x = X - 15; x <= X + 15; x++) ink(x, otherEdge - direction * 18, 5, tone);
            int rx = 8, ry = 5, area = 0;
            for (int dy = -ry; dy <= ry; dy++) for (int dx = -rx; dx <= rx; dx++) {
                if (dx * dx / (float) (rx * rx) + dy * dy / (float) (ry * ry) <= 1) {
                    ink(X + dx, center + dy, 2, 0);
                    area++;
                }
            }
            int shaft = X - direction * (rx - 1), tip = center + direction * 20;
            for (int y = Math.min(center, tip); y <= Math.max(center, tip); y++) {
                ink(shaft, y, 1, 0);
                ink(shaft + 1, y, 1, 0);
            }
            head = HEAD.newInstance(area, X - rx, X + rx, center - ry, center + ry,
                    (float) X, (float) center);
        }

        void ink(int x, int y, int label, int tone) {
            gray[y * WIDTH + x] = (byte) tone;
            labels[y * WIDTH + x] = (byte) label;
        }

        void drawStaff(OmrScoreInterpreter.Staff staff, int missing) {
            for (int row = 0; row < 5; row++) {
                if (row == missing) continue;
                for (int x = 20; x < WIDTH - 20; x++)
                    ink(x, Math.round(staff.top + row * staff.gap), 4, 0);
            }
        }

        Object owner() throws Exception {
            return OWNER.invoke(null, labels, gray, WIDTH, HEIGHT, List.of(upper, lower), head);
        }
    }

    @Test public void independentShortLedgerAtSeveralInkTonesOwnsTheReversedStem() throws Exception {
        for (boolean fromUpper : new boolean[]{true, false})
            for (int tone : new int[]{145, 165, 180, 195}) {
                var page = new Fixture(fromUpper, tone, true, true, false, false, false);
                assertSame(page.own, page.owner());
            }
    }

    @Test public void faintRuleNeedsStrongContrastBothExposedWingsAndSemanticSupport() throws Exception {
        for (boolean fromUpper : new boolean[]{true, false}) {
            var noContrast = new Fixture(fromUpper, 240, true, true, false, false, false);
            assertSame(noContrast.other, noContrast.owner());
            var noSemantic = new Fixture(fromUpper, 195, false, true, false, false, false);
            assertSame(noSemantic.other, noSemantic.owner());
            var oneWing = new Fixture(fromUpper, 195, true, false, false, false, false);
            assertSame(oneWing.other, oneWing.owner());
        }
    }

    @Test public void longPaleRuleAndCompetingPrintedLedgerPreserveThePreviousOwner() throws Exception {
        for (boolean fromUpper : new boolean[]{true, false}) {
            var longRule = new Fixture(fromUpper, 195, true, true, true, false, false);
            assertSame(longRule.other, longRule.owner());
            var competing = new Fixture(fromUpper, 195, true, true, false, true, false);
            assertSame(competing.other, competing.owner());
            var missingStaff = new Fixture(fromUpper, 195, true, true, false, false, true);
            assertSame(missingStaff.other, missingStaff.owner());
        }
    }
}
