// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.lang.reflect.Constructor;
import java.lang.reflect.Method;
import java.util.Arrays;
import java.util.List;
import org.junit.Test;
import static org.junit.Assert.*;

/** Isolated small ledger head and shaft geometry, including a neighboring principal and paired rails. */
public final class SmallReversedLedgerStaffOwnershipTest {
    private static final int WIDTH = 520, HEIGHT = 560, X = 320, GAP = 18;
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
        final int direction, center, edge;
        final Object head;

        Fixture(boolean fromUpper, boolean ledger, boolean rectangle, boolean beam,
                boolean longShaft, boolean addPrincipal) throws Exception {
            Arrays.fill(gray, (byte) 255);
            upper = new OmrScoreInterpreter.Staff(90, fromUpper ? 162 : 138, fromUpper ? 18 : 12);
            float lowerTop = upper.bottom + 65;
            lower = new OmrScoreInterpreter.Staff(lowerTop, lowerTop + (fromUpper ? 48 : 72), fromUpper ? 12 : 18);
            upper.count = lower.count = 2;
            lower.index = 1;
            own = fromUpper ? upper : lower;
            other = fromUpper ? lower : upper;
            direction = fromUpper ? 1 : -1;
            edge = (int) (fromUpper ? own.bottom : own.top);
            center = edge + direction * 27;
            drawStaff(upper);
            drawStaff(lower);
            for (int x : new int[]{20, 180, 500})
                for (int yy = 90; yy <= lower.bottom; yy++) ink(x, yy, 1);
            if (ledger) rule(X, edge + direction * 18, 10);
            int area = ellipse(X, center, 6, 4, rectangle);
            int shaft = X - direction * 5;
            int tip = center + direction * (longShaft ? 35 : 23);
            drawShaft(shaft, center, tip);
            if (beam) {
                int next = X + 25;
                int secondY = center - direction * 9;
                ellipse(next, secondY, 6, 4, false);
                if (ledger) rule(next, edge + direction * 18, 10);
                int nextShaft = next - direction * 5;
                drawShaft(nextShaft, secondY, tip);
                for (int y : new int[]{tip, tip - direction * 6})
                    for (int x = shaft; x <= nextShaft; x++)
                        for (int k = 0; k < 3; k++) ink(x, y - direction * k, 5);
            }
            if (addPrincipal) {
                int principalX = X + (beam ? 72 : 43), principalY = edge - direction * 9;
                ellipse(principalX, principalY, 12, 8, false);
                drawShaft(principalX + direction * 11, principalY, principalY - direction * 56);
            }
            head = HEAD.newInstance(area, X - 6, X + 6, center - 4, center + 4,
                    (float) X, (float) center);
        }

        void ink(int x, int y, int label) {
            labels[y * WIDTH + x] = (byte) label;
            gray[y * WIDTH + x] = 0;
        }
        void drawStaff(OmrScoreInterpreter.Staff staff) {
            for (int row = 0; row < 5; row++)
                for (int x = 20; x <= 500; x++)
                    ink(x, Math.round(staff.top + row * staff.gap), 4);
        }
        void rule(int x, int y, int radius) {
            for (int xx = x - radius; xx <= x + radius; xx++) ink(xx, y, 5);
        }
        void drawShaft(int x, int y, int tip) {
            for (int yy = Math.min(y, tip); yy <= Math.max(y, tip); yy++) {
                ink(x, yy, 1);
                ink(x + 1, yy, 1);
            }
        }
        int ellipse(int x, int y, int rx, int ry, boolean rectangle) {
            int area = 0;
            for (int dx = -rx; dx <= rx; dx++) for (int dy = -ry; dy <= ry; dy++)
                if (rectangle || dx * dx / (float) (rx * rx) + dy * dy / (float) (ry * ry) <= 1) {
                    ink(x + dx, y + dy, 2);
                    area++;
                }
            return area;
        }
        Object owner() throws Exception {
            return OWNER.invoke(null, labels, gray, WIDTH, HEIGHT, List.of(upper, lower), head);
        }
        ScoreNoteEvent recognizedTarget() {
            var measures = OmrMeasurePostProcessor.process(labels, gray, WIDTH, HEIGHT);
            return OmrScoreInterpreter.analyzePage(labels, gray, WIDTH, HEIGHT, measures,
                    gray.clone(), List.of()).score().notes().stream().filter(n -> {
                        var bar = measures.get(n.measureIndex());
                        double x = (bar.left() + n.positionInMeasure() * (bar.right() - bar.left())) * WIDTH;
                        return Math.abs(x - X) <= 4 && Math.abs(n.pageY() * HEIGHT - center) <= 4;
                    }).findFirst().orElseThrow();
        }
    }

    @Test public void reducedHeadWithSinglePrintedLedgerRetainsThePhysicalStaff() throws Exception {
        for (boolean fromUpper : new boolean[]{true, false}) {
            var page = new Fixture(fromUpper, true, false, false, false, false);
            assertSame(page.own, page.owner());
        }
    }

    @Test public void missingLedgerOrRectangularFragmentCannotClaimTheOtherStaff() throws Exception {
        for (boolean fromUpper : new boolean[]{true, false}) {
            var missing = new Fixture(fromUpper, false, false, false, false, false);
            assertSame(missing.other, missing.owner());
            var rectangle = new Fixture(fromUpper, true, true, false, false, false);
            assertSame(rectangle.other, rectangle.owner());
        }
    }

    @Test public void normalRecognitionKeepsAnAcceptedSmallLedgerHeadOnItsPhysicalStaff() throws Exception {
        for (boolean fromUpper : new boolean[]{true, false})
            for (boolean beam : new boolean[]{false, true}) {
                var page = new Fixture(fromUpper, true, false, beam, true, true);
                var target = page.recognizedTarget();
                assertEquals(page.own.index, target.staffIndex());
                assertEquals(2, target.staffCount());
            }
    }
}
