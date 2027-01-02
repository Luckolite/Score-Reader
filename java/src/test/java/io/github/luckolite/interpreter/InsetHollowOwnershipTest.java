// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.lang.reflect.Constructor;
import java.lang.reflect.Method;
import java.util.Arrays;
import java.util.List;
import org.junit.Test;
import static org.junit.Assert.*;

/** A physically short row cannot own a head outside its printed horizontal extent. */
public final class InsetHollowOwnershipTest {
    private static final int WIDTH = 1040, HEIGHT = 650;
    private static final int[] BARS = {80, 250, 420, 590, 760, 930};
    private static final Class<?> COMPONENT;
    private static final Constructor<?> HEAD;
    private static final Method FIND, OWNER, INSET_OWNER;
    static {
        try {
            COMPONENT = Class.forName(OmrScoreInterpreter.class.getName() + "$Component");
            HEAD = COMPONENT.getDeclaredConstructors()[0];
            HEAD.setAccessible(true);
            FIND = PrintedStaffDiscovery.class.getDeclaredMethod("findStaffs", byte[].class, byte[].class,
                    int.class, int.class, List.class);
            FIND.setAccessible(true);
            OWNER = StaffHeadAssignment.class.getDeclaredMethod("staffForHead", byte[].class, byte[].class,
                    int.class, int.class, List.class, COMPONENT);
            OWNER.setAccessible(true);
            INSET_OWNER = StaffHeadAssignment.class.getDeclaredMethod("insetStaffLedgerOwner", byte[].class, byte[].class,
                    int.class, int.class, List.class, COMPONENT);
            INSET_OWNER.setAccessible(true);
        } catch (ReflectiveOperationException e) {
            throw new ExceptionInInitializerError(e);
        }
    }

    private record Geometry(byte[] labels, byte[] gray, List<OmrScoreInterpreter.Staff> staffs,
                            Object head, int expectedTop) {}

    private static void ink(byte[] labels, byte[] gray, int x, int y, int symbol) {
        labels[y * WIDTH + x] = (byte) symbol;
        gray[y * WIDTH + x] = 0;
    }

    private static void drawStaff(byte[] labels, byte[] gray, int top, int gap, int left, int right) {
        for (int line = 0; line < 5; line++)
            for (int x = left; x <= right; x++) ink(labels, gray, x, top + line * gap, 4);
        for (int bar : BARS) if (left <= bar && bar <= right)
            for (int y = top; y <= top + 4 * gap; y++) ink(labels, gray, bar, y, 1);
    }

    private enum HeadKind { HOLLOW, OPEN, SHORT_AWAY, BARE_FILLED }

    private static Geometry geometry(boolean upperInset, int insetGap, boolean rightInset, boolean fullWidth,
            boolean insideInset, boolean nearInset, boolean completeLedgers, int separation, HeadKind kind) throws Exception {
        int principalTop = upperInset ? 340 : 100, principalBottom = principalTop + 64;
        int insetTop = upperInset ? principalTop - separation * 16 - 4 * insetGap : principalBottom + separation * 16;
        int left = fullWidth || !rightInset ? 80 : 590;
        int right = fullWidth || rightInset ? 930 : 420;
        int x = insideInset ? (rightInset ? 680 : 250)
                : (rightInset ? (nearInset ? 510 : 320) : (nearInset ? 500 : 680));
        int y = insideInset ? insetTop + 2 * insetGap
                : upperInset ? principalTop - separation * 16 - 8 : principalBottom + separation * 16 + 8;
        int direction = upperInset ? 1 : -1;
        int gap = insideInset ? insetGap : 16;
        byte[] labels = new byte[WIDTH * HEIGHT], gray = new byte[labels.length];
        Arrays.fill(gray, (byte) 255);
        drawStaff(labels, gray, principalTop, 16, 80, 930);
        drawStaff(labels, gray, insetTop, insetGap, left, right);
        int rx = Math.round(gap * .625f), ry = Math.round(gap * .375f);
        if (!insideInset) {
            int ledgerHalf = rx + Math.round(gap * .37f);
            int rules = completeLedgers ? separation : Math.max(0, separation - 2);
            for (int rule = 1; rule <= rules; rule++) {
                int row = upperInset ? principalTop - rule * gap : principalBottom + rule * gap;
                for (int xx = x - ledgerHalf; xx <= x + ledgerHalf; xx++) ink(labels, gray, xx, row, 5);
            }
        }
        int area = 0;
        for (int dy = -ry; dy <= ry; dy++)
            for (int dx = -rx; dx <= rx; dx++)
                if (dx * dx / (double) (rx * rx) + dy * dy / (double) (ry * ry) <= 1) {
                    labels[(y + dy) * WIDTH + x + dx] = 2;
                    double radius = dx * dx / (double) (rx * rx) + dy * dy / (double) (ry * ry);
                    if ((kind == HeadKind.SHORT_AWAY || kind == HeadKind.BARE_FILLED || radius >= .43)
                            && !(kind == HeadKind.OPEN && dy < 0 && Math.abs(dx) <= 3))
                        gray[(y + dy) * WIDTH + x + dx] = 0;
                    area++;
                }
        if (kind == HeadKind.SHORT_AWAY) {
            int shaft = x + direction * (rx - 1), tip = y - direction * Math.round(gap * 1.7f);
            for (int row = Math.min(y, tip); row <= Math.max(y, tip); row++) {
                ink(labels, gray, shaft, row, 1);
                ink(labels, gray, shaft + 1, row, 1);
            }
        }
        var measures = OmrMeasurePostProcessor.process(labels, gray, WIDTH, HEIGHT);
        @SuppressWarnings("unchecked") List<OmrScoreInterpreter.Staff> staffs =
                (List<OmrScoreInterpreter.Staff>) FIND.invoke(null, labels, gray, WIDTH, HEIGHT, measures);
        assertEquals(2, staffs.size());
        Object component = HEAD.newInstance(area, x - rx, x + rx, y - ry, y + ry, (float) x, (float) y);
        return new Geometry(labels, gray, staffs, component, insideInset ? insetTop : principalTop);
    }

    @Test public void closedHollowAndShortAwayHeadsKeepPrincipalLedgerStaff() throws Exception {
        for (HeadKind kind : new HeadKind[]{HeadKind.HOLLOW, HeadKind.SHORT_AWAY})
            for (boolean upper : new boolean[]{true, false})
                for (int gap : new int[]{9, 12, 16})
                    for (boolean right : new boolean[]{true, false})
                        for (boolean near : new boolean[]{true, false}) {
                            var g = geometry(upper, gap, right, false, false, near, true, 4, kind);
                            var owner = (OmrScoreInterpreter.Staff) OWNER.invoke(null, g.labels, g.gray,
                                    WIDTH, HEIGHT, g.staffs, g.head);
                            assertNotNull(owner);
                            assertEquals(g.expectedTop, owner.top, .1);
                        }
    }

    @Test public void visibleOrIncompleteInsetAndUnprovedHeadCannotTriggerOverride() throws Exception {
        for (boolean upper : new boolean[]{true, false})
            for (HeadKind kind : new HeadKind[]{HeadKind.HOLLOW, HeadKind.SHORT_AWAY}) {
                var visible = geometry(upper, 12, true, false, true, false, true, 4, kind);
                assertNull(INSET_OWNER.invoke(null, visible.labels, visible.gray, WIDTH, HEIGHT, visible.staffs, visible.head));
                var owner = (OmrScoreInterpreter.Staff) OWNER.invoke(null, visible.labels, visible.gray,
                            WIDTH, HEIGHT, visible.staffs, visible.head);
                assertNotNull(owner);
                assertEquals(visible.expectedTop, owner.top, .1);
                var full = geometry(upper, 12, true, true, false, false, true, 4, kind);
                assertNull(INSET_OWNER.invoke(null, full.labels, full.gray, WIDTH, HEIGHT, full.staffs, full.head));
                var incomplete = geometry(upper, 12, true, false, false, false, false, 4, kind);
                assertNull(INSET_OWNER.invoke(null, incomplete.labels, incomplete.gray,
                        WIDTH, HEIGHT, incomplete.staffs, incomplete.head));
            }
        for (HeadKind kind : new HeadKind[]{HeadKind.OPEN, HeadKind.BARE_FILLED})
            for (boolean upper : new boolean[]{true, false}) {
                var g = geometry(upper, 12, true, false, false, false, true, 4, kind);
                assertNull(INSET_OWNER.invoke(null, g.labels, g.gray, WIDTH, HEIGHT, g.staffs, g.head));
            }
    }
}
