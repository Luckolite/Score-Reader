// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import static org.junit.Assert.assertEquals;
import java.lang.reflect.Constructor;
import java.lang.reflect.Method;
import java.util.Arrays;
import org.junit.Test;

/** Procedural noteheads near the first-ledger pitch boundary. */
public class FirstLedgerSpaceTest {
    private enum Ink { NONE, LEDGER, NEIGHBOR, BRIDGE, LONG_RULE, TIPS, SLUR, ARC, PARTIAL }
    private static final int W = 300, H = 240, X = 150, Y = 166;

    private static int step(int gap, boolean space, Ink mark) throws Exception {
        return step(gap, space, mark, 1.3f, 1.3f);
    }

    private static int step(int gap, boolean space, Ink mark, float phase, float printed) throws Exception {
        int rx = Math.round(.6f * gap), ry = Math.round(.42f * gap);
        float bottom = Y - phase * gap;
        byte[] gray = new byte[W * H];
        Arrays.fill(gray, (byte)245);
        for (int k = 0; k < 5; k++)
            for (int j = X - 4 * gap; j <= X + 4 * gap; j++)
                gray[(Math.round(Y - printed * gap) - k * gap) * W + j] = 20;
        for (int i = -ry; i <= ry; i++)
            for (int j = -rx; j <= rx; j++)
                if (i * i * rx * rx + j * j * ry * ry <= rx * rx * ry * ry)
                    gray[(Y + i) * W + X + j] = 16;
        for (int i = 0; i < 3 * gap; i++) gray[(Y - i) * W + X + rx] = 16;
        if (space)
            for (int j = -gap; j <= (mark == Ink.PARTIAL ? rx : gap); j++)
                gray[(Math.round(bottom) + gap) * W + X + j] = 20;
        for (int i = -4 * gap; i <= 4 * gap; i++) {
            int row = Y;
            if (mark == Ink.NONE) continue;
            if (mark == Ink.LEDGER && Math.abs(i) > rx + Math.round(.42f * gap)) continue;
            if (mark == Ink.NEIGHBOR || mark == Ink.BRIDGE) {
                boolean extension = -i <= rx + gap + 1
                        && -i >= (mark == Ink.BRIDGE ? 0 : rx + Math.round(.87f * gap));
                if (!extension && Math.abs(i) > rx + Math.round(.45f * gap)) continue;
            }
            if (mark == Ink.TIPS && (Math.abs(i) <= rx + 1
                    || Math.abs(i) > rx + 1 + Math.round(.13f * gap))) continue;
            if (mark == Ink.SLUR || mark == Ink.ARC || mark == Ink.PARTIAL) {
                double t = (double)i / gap;
                if (Math.abs(t) > 2) continue;
                row += (int)Math.round((mark != Ink.ARC
                        ? .15 * t * t - .10 : .26 * t * t - .16) * gap);
            }
            gray[row * W + X + i] = 15;
        }
        Class<?> type = Arrays.stream(OmrScoreInterpreter.class.getDeclaredClasses())
                .filter(c -> c.getSimpleName().equals("Component")).findFirst().orElseThrow();
        Constructor<?> ctor = type.getDeclaredConstructor(int.class, int.class, int.class,
                int.class, int.class, float.class, float.class);
        ctor.setAccessible(true);
        Object head = ctor.newInstance((2 * rx + 1) * (2 * ry + 1) * 3 / 4,
                X - rx, X + rx, Y - ry, Y + ry, (float)X, (float)Y);
        var staff = new OmrScoreInterpreter.Staff(bottom - 4 * gap, bottom, gap);
        Method m = OmrScoreInterpreter.class.getDeclaredMethod("staffLedgerStep",
                OmrScoreInterpreter.Staff.class, byte[].class, byte[].class, int.class, int.class,
                type, float.class, float.class);
        m.setAccessible(true);
        return (int)m.invoke(null, staff, gray, gray.clone(), W, H, head, bottom, (float)gap);
    }

    @Test public void nearCrossbarIsNotAnExtensionOfTheLedger() throws Exception {
        for (int gap : new int[] {12, 16, 20, 24}) {
            assertEquals(-2, step(gap, false, Ink.NEIGHBOR));
            assertEquals(-3, step(gap, false, Ink.BRIDGE));
        }
    }

    @Test public void acceptsThinLedgerThroughTheHead() throws Exception {
        for (int gap : new int[] {12, 16, 20, 24}) assertEquals(-2, step(gap, false, Ink.LEDGER));
    }

    @Test public void crossingCurveDoesNotMoveTheSpaceBelowAnExistingLedger() throws Exception {
        for (int gap : new int[] {12, 16, 20, 24}) {
            assertEquals(-3, step(gap, true, Ink.NONE));
            assertEquals(-3, step(gap, true, Ink.SLUR));
            assertEquals(-3, step(gap, true, Ink.ARC));
        }
    }

    @Test public void crossingSlurWithOneFadedLedgerWingLeavesTheSpaceAlone() throws Exception {
        assertEquals(-3, step(16, true, Ink.PARTIAL));
    }

    @Test public void twoDetachedSpecksDoNotProveALedger() throws Exception {
        for (int gap : new int[] {12, 16, 20, 24}) assertEquals(-3, step(gap, false, Ink.TIPS));
    }

    @Test public void bareHeadAndContinuousRuleLeavePitchAlone() throws Exception {
        for (int gap : new int[] {12, 16, 20, 24}) {
            assertEquals(-3, step(gap, false, Ink.NONE));
            assertEquals(-3, step(gap, false, Ink.LONG_RULE));
        }
    }

    private static int crowded(boolean bottomRule, boolean ledger, boolean outer) throws Exception {
        int gap = 16, rx = 12, ry = 9;
        float bottom = Y - 29;
        byte[] gray = new byte[W * H];
        Arrays.fill(gray, (byte) 245);
        for (int j = 0; j < 5; j++)
            if (j != 0 || bottomRule)
                Arrays.fill(gray, ((int) bottom - j * gap) * W + X - 60,
                        ((int) bottom - j * gap) * W + X + 61, (byte) 20);
        // Neighboring ink masks the rule just outside the segmented head.
        for (int j = -6; j <= 6; j++) {
            int row = ((int) bottom + j) * W;
            Arrays.fill(gray, row + X - 23, row + X - 12, (byte) 20);
        }
        for (int dy = -7; dy <= 7; dy++)
            for (int dx = -10; dx <= 10; dx++) {
                double radius = dx * dx / 100.0 + dy * dy / 49.0;
                if (radius <= 1 && radius > .25) gray[(Y + dy) * W + X + dx] = 20;
            }
        if (ledger) Arrays.fill(gray, (Y - 13) * W + X - 18, (Y - 13) * W + X + 19, (byte) 20);
        if (outer) Arrays.fill(gray, (Y + 3) * W + X - 18, (Y + 3) * W + X + 19, (byte) 20);
        Class<?> type = Arrays.stream(OmrScoreInterpreter.class.getDeclaredClasses())
                .filter(c -> c.getSimpleName().equals("Component")).findFirst().orElseThrow();
        Constructor<?> ctor = type.getDeclaredConstructor(int.class, int.class, int.class,
                int.class, int.class, float.class, float.class);
        ctor.setAccessible(true);
        Object head = ctor.newInstance((2 * rx + 1) * (2 * ry + 1) * 3 / 4,
                X - rx, X + rx, Y - ry, Y + ry, (float)X, (float)Y);
        var staff = new OmrScoreInterpreter.Staff(bottom - 4 * gap, bottom, gap);
        Method m = OmrScoreInterpreter.class.getDeclaredMethod("staffLedgerStep",
                OmrScoreInterpreter.Staff.class, byte[].class, byte[].class, int.class, int.class,
                type, float.class, float.class);
        m.setAccessible(true);
        return (int)m.invoke(null, staff, gray, gray.clone(), W, H, head, bottom, (float)gap);
    }

    @Test public void crowdedBottomRuleStillLocatesSpaceBelowOneLedger() throws Exception {
        assertEquals(-3, crowded(true, true, false));
        assertEquals(-4, crowded(false, true, false));
        assertEquals(-4, crowded(true, false, false));
        assertEquals(-4, crowded(true, true, true));
    }

    @Test public void firstLedgerInsideBiasedFrameNeedsIndependentStaffEdge() throws Exception {
        for (int gap : new int[]{12, 16, 20, 24}) {
            assertEquals(-2, step(gap, false, Ink.NEIGHBOR, .74f, 1f));
            assertEquals(-1, step(gap, false, Ink.NEIGHBOR, .74f, .74f));
            for (var other : new Ink[]{Ink.NONE, Ink.LONG_RULE, Ink.BRIDGE, Ink.TIPS, Ink.ARC})
                assertEquals(-1, step(gap, false, other, .74f, 1f));
        }
    }
}
