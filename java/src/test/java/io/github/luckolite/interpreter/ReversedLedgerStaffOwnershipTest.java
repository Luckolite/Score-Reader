// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import org.junit.Test;
import java.lang.reflect.Constructor;
import java.lang.reflect.Method;
import java.util.Arrays;
import java.util.List;
import static org.junit.Assert.assertSame;

/** Physical short ledger and an outward short stem independently identify a single head. */
public final class ReversedLedgerStaffOwnershipTest {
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

        Fixture(boolean fromUpper, boolean ledger, boolean competingLedger,
                boolean longRule, boolean missingStaffRail) throws Exception {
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
            drawStaff(own, missingStaffRail ? 2 : -1);
            drawStaff(other, -1);
            if (ledger) horizontal(edge + direction * 12, longRule ? 200 : 12, 5);
            if (competingLedger) horizontal(otherEdge - direction * 18, 15, 5);
            int rx = 8, ry = 5, area = 0;
            for (int dy = -ry; dy <= ry; dy++) for (int dx = -rx; dx <= rx; dx++) {
                if (dx * dx / (float) (rx * rx) + dy * dy / (float) (ry * ry) <= 1) {
                    ink(X + dx, center + dy, 2);
                    area++;
                }
            }
            int shaft = X - direction * (rx - 1);
            int tip = center + direction * 20;
            for (int y = Math.min(center, tip); y <= Math.max(center, tip); y++) {
                ink(shaft, y, 1);
                ink(shaft + 1, y, 1);
            }
            head = HEAD.newInstance(area, X - rx, X + rx, center - ry, center + ry,
                    (float) X, (float) center);
        }

        void ink(int x, int y, int label) {
            gray[y * WIDTH + x] = 0;
            labels[y * WIDTH + x] = (byte) label;
        }

        void horizontal(int y, int half, int label) {
            for (int x = X - half; x <= X + half; x++) ink(x, y, label);
        }

        void drawStaff(OmrScoreInterpreter.Staff staff, int missing) {
            for (int row = 0; row < 5; row++) {
                if (row == missing) continue;
                for (int x = 20; x < WIDTH - 20; x++)
                    ink(x, Math.round(staff.top + row * staff.gap), 4);
            }
        }

        Object owner() throws Exception {
            return OWNER.invoke(null, labels, gray, WIDTH, HEIGHT, List.of(upper, lower), head);
        }
    }

    @Test public void completeSingleLedgerRetainsThePhysicalStaffDespiteTheOutwardStem() throws Exception {
        for (boolean fromUpper : new boolean[]{true, false}) {
            Fixture page = new Fixture(fromUpper, true, false, false, false);
            assertSame(page.own, page.owner());
        }
    }

    @Test public void noLedgerOrCompetingPrintedLedgerRetainsTheStemDecision() throws Exception {
        for (boolean fromUpper : new boolean[]{true, false}) {
            Fixture absent = new Fixture(fromUpper, false, false, false, false);
            assertSame(absent.other, absent.owner());
            Fixture ambiguous = new Fixture(fromUpper, true, true, false, false);
            assertSame(ambiguous.other, ambiguous.owner());
        }
    }

    @Test public void longRuleOrUnverifiedStaffPhaseCannotOverrideTheStem() throws Exception {
        for (boolean fromUpper : new boolean[]{true, false}) {
            Fixture longRule = new Fixture(fromUpper, true, false, true, false);
            assertSame(longRule.other, longRule.owner());
            Fixture incomplete = new Fixture(fromUpper, true, false, false, true);
            assertSame(incomplete.other, incomplete.owner());
        }
    }
}
