// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.lang.reflect.Constructor;
import java.lang.reflect.Method;
import java.util.Arrays;
import java.util.List;
import org.junit.Test;
import static org.junit.Assert.*;

/** Exact staff contours, ledger rules and attached shafts with independent ownership. */
public final class LocalStaffAssignmentTest {
    private static final int WIDTH = 520, HEIGHT = 560, X = 320;
    private static final Class<?> COMPONENT;
    private static final Constructor<?> HEAD;
    private static final Method OWNER, INNER;

    static {
        try {
            COMPONENT = Class.forName(OmrScoreInterpreter.class.getName() + "$Component");
            HEAD = COMPONENT.getDeclaredConstructors()[0];
            HEAD.setAccessible(true);
            OWNER = OmrScoreInterpreter.class.getDeclaredMethod("staffForHead", byte[].class,
                    byte[].class, int.class, int.class, List.class, COMPONENT);
            OWNER.setAccessible(true);
            INNER = OmrScoreInterpreter.class.getDeclaredMethod("innerLedgerCount", byte[].class,
                    int.class, int.class, COMPONENT, OmrScoreInterpreter.Staff.class);
            INNER.setAccessible(true);
        } catch (ReflectiveOperationException e) {
            throw new ExceptionInInitializerError(e);
        }
    }

    private final byte[] gray = new byte[WIDTH * HEIGHT], labels = new byte[gray.length];
    private final OmrScoreInterpreter.Staff upper, lower;
    private final int shift;
    private final boolean printedPhase;

    private LocalStaffAssignmentTest(int upperGap, int lowerGap, int shift,
            boolean paired, boolean printedPhase) {
        Arrays.fill(gray, (byte) 255);
        this.shift = shift;
        this.printedPhase = printedPhase;
        upper = new OmrScoreInterpreter.Staff(100, 100 + 4 * upperGap, upperGap);
        float lowerTop = upper.bottom + 70;
        lower = new OmrScoreInterpreter.Staff(lowerTop, lowerTop + 4 * lowerGap, lowerGap);
        if (paired) {
            upper.count = lower.count = 2;
            lower.index = 1;
        }
        drawStaff(upper);
        drawStaff(lower);
    }

    public LocalStaffAssignmentTest() {
        this(16, 16, 0, true, false);
    }

    private void ink(int x, int y, int label) {
        labels[y * WIDTH + x] = (byte) label;
        gray[y * WIDTH + x] = 0;
    }

    private void drawStaff(OmrScoreInterpreter.Staff staff) {
        staff.printedPhase = printedPhase;
        staff.pitchTrack = StaffPitchTrack.fromVerifiedSamples(List.of(
                new float[]{20, staff.bottom, staff.gap},
                new float[]{230, staff.bottom + shift, staff.gap},
                new float[]{410, staff.bottom + shift, staff.gap},
                new float[]{500, staff.bottom, staff.gap}));
        for (int x = 20; x <= 500; x++) {
            float[] at = staff.pitchTrack.at(x);
            for (int line = 0; line < 5; line++)
                ink(x, Math.round((printedPhase ? staff.bottom : at[0]) - line * at[1]), 4);
        }
    }

    private Object ledgerHead(OmrScoreInterpreter.Staff staff, int direction, float depth,
            boolean complete, boolean shaft) throws Exception {
        float gap = staff.gap;
        float edge = (direction > 0 ? staff.bottom : staff.top) + (printedPhase ? 0 : shift);
        int y = Math.round(edge + direction * depth * gap);
        int rx = Math.round(gap * .64f), ry = Math.round(gap * .42f);
        int halfRule = rx + Math.max(2, Math.round(gap * .36f));
        int count = complete ? (int) depth : Math.min(1, (int) depth);
        for (int i = 1; i <= count; i++)
            for (int x = X - halfRule; x <= X + halfRule; x++)
                ink(x, Math.round(edge + direction * i * gap), 5);
        int area = 0;
        for (int dy = -ry; dy <= ry; dy++)
            for (int dx = -rx; dx <= rx; dx++)
                if (dx * dx / (float)(rx * rx) + dy * dy / (float)(ry * ry) <= 1) {
                    ink(X + dx, y + dy, 2);
                    area++;
                }
        if (shaft) {
            int column = X + direction * (rx - 1);
            int tip = Math.round(edge - direction * gap * 1.15f);
            for (int row = Math.min(y, tip); row <= Math.max(y, tip); row++) {
                ink(column, row, 1);
                ink(column + 1, row, 1);
            }
        }
        return HEAD.newInstance(area, X - rx, X + rx, y - ry, y + ry, (float) X, (float) y);
    }

    private Object owner(Object head) throws Exception {
        return OWNER.invoke(null, labels, gray, WIDTH, HEIGHT, List.of(upper, lower), head);
    }

    @Test public void followsVerifiedFramesAndCountsOnlyTheLocalLedgerPhase() throws Exception {
        for (int shift : new int[]{-24, -8, -4, -2, 2, 4, 8, 24}) {
            var a = new LocalStaffAssignmentTest(16, 16, shift, true, false);
            Object upperHead = a.ledgerHead(a.upper, 1, 2, true, true);
            assertSame(a.upper, a.owner(upperHead));
            assertEquals(1, INNER.invoke(null, a.gray, WIDTH, HEIGHT, upperHead, a.upper));
            var b = new LocalStaffAssignmentTest(16, 16, shift, true, false);
            Object lowerHead = b.ledgerHead(b.lower, -1, 2, true, true);
            assertSame(b.lower, b.owner(lowerHead));
            assertEquals(1, INNER.invoke(null, b.gray, WIDTH, HEIGHT, lowerHead, b.lower));
        }
    }

    @Test public void completePrintedPhaseVetoesAConflictingTrack() throws Exception {
        for (int shift : new int[]{-24, -8, -4, 4, 8, 24}) {
            var page = new LocalStaffAssignmentTest(16, 16, shift, true, true);
            Object head = page.ledgerHead(page.lower, -1, 2, true, true);
            assertSame(page.lower, page.owner(head));
            assertEquals(1, INNER.invoke(null, page.gray, WIDTH, HEIGHT, head, page.lower));
        }
    }

    @Test public void largerLowerStaffNeedsItsCompleteShortRulesAndShaft() throws Exception {
        for (boolean paired : new boolean[]{false, true}) {
            var complete = new LocalStaffAssignmentTest(12, 18, 0, paired, false);
            Object head = complete.ledgerHead(complete.lower, -1, 2.5f, true, true);
            assertSame(complete.lower, complete.owner(head));
            var incomplete = new LocalStaffAssignmentTest(12, 18, 0, paired, false);
            head = incomplete.ledgerHead(incomplete.lower, -1, 2.5f, false, true);
            assertSame(incomplete.upper, incomplete.owner(head));
        }
    }

    @Test public void fractionalCenterDoesNotConvertAnAdjacentLedgerIntoAnInnerRule() throws Exception {
        var page = new LocalStaffAssignmentTest(16, 16, 0, true, false);
        Object head = page.ledgerHead(page.lower, -1, 2.67f, true, false);
        assertEquals(1, INNER.invoke(null, page.gray, WIDTH, HEIGHT, head, page.lower));
    }

    @Test public void distantInkOutsideTheAdmittedStaffRangeStaysUnassigned() throws Exception {
        var page = new LocalStaffAssignmentTest(16, 16, 24, true, false);
        // A dark island near the bottom edge has no ledger series or a staff-reaching shaft.
        Object head = page.ledgerHead(page.lower, 1, 6.5f, false, false);
        assertNull(page.owner(head));
    }

    @Test public void localPrintedRulesOutweighAStemAimedAtTheNextRow() throws Exception {
        int w = 1600, h = 400, x = 200, y = 207;
        var first = new OmrScoreInterpreter.Staff(122, 170, 12);
        var second = new OmrScoreInterpreter.Staff(242, 290, 12);
        first.pitchSlope = second.pitchSlope = 77f / 600;
        var head = HEAD.newInstance(154, x-7, x+7, y-6, y+6, (float)x, (float)y);
        var proof = OmrScoreInterpreter.class.getDeclaredMethod("insideSlopingRow",
                byte[].class, int.class, int.class, COMPONENT, first.getClass(), first.getClass());
        proof.setAccessible(true);
        var image = new byte[w*h];
        Arrays.fill(image, (byte)255);
        assertEquals(false, proof.invoke(null, image, w,h, head, second,first));
        for (int col = x - 60; col <= x + 60; col++) {
            if (Math.abs(col-x)<9) continue;
            int floor = Math.round(290 + second.pitchSlope * (col-w/2));
            for (int row = 0; row < 5; row++) image[(floor - row*12)*w+col]=0;
        }
        assertEquals(true, proof.invoke(null, image, w,h, head, second,first));
        assertSame(second, OWNER.invoke(null,new byte[w*h],image,w,h,List.of(first,second),head));
        first.count = 2;
        assertEquals(false, proof.invoke(null, image, w,h, head, second,first));
        first.count = 1;
        first.pitchSlope = 0;
        assertEquals(false, proof.invoke(null, image, w,h, head, second,first));
    }
}
