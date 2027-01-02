// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import static org.junit.Assert.assertEquals;

import java.util.Arrays;
import java.util.List;
import org.junit.Test;

/** Synthetic double-beamed notes with independent articulation and augmentation marks. */
public class DescendingStaccatoDotOwnershipTest {
    private static final int WIDTH = 170;
    private static final int HEIGHT = 170;
    private static final float STAFF_GAP = 16.5f;

    @Test
    public void aFollowingLowerHeadOwnsItsCenteredUpperDot() throws Exception {
        assertEquals(1, count(true, true, true));
    }

    @Test
    public void removingArticulationOrBreakingBeamPreservesBothDotReads() throws Exception {
        assertEquals(2, count(false, true, true));
        assertEquals(2, count(true, false, true));
    }

    @Test
    public void aDoubleDotWithoutTheFollowingOwnerStaysDouble() throws Exception {
        assertEquals(2, count(true, true, false));
    }

    @Test
    public void followingStaccatoKeepsItsOwnerWithinOrAcrossDoubledRails() throws Exception {
        for (boolean split : List.of(false, true)) {
            assertEquals(true, ownsFollowingDot(split, true, true, false));
            assertEquals(false, ownsFollowingDot(split, false, true, false));
            assertEquals(false, ownsFollowingDot(split, true, false, false));
            assertEquals(false, ownsFollowingDot(split, true, true, true));
        }
    }

    private static boolean ownsFollowingDot(
            boolean split, boolean haveStaccato, boolean haveRightRails, boolean useTrueDot) throws Exception {
        var gray = new byte[WIDTH * HEIGHT];
        Arrays.fill(gray, (byte) 255);
        int[] x = {29, 63, 97, 135};
        int[] y = {80, 64, 72, 55};
        int firstTip = 129, secondTip = split ? 113 : firstTip;
        for (int i = 0; i < x.length; i++) {
            oval(gray, x[i], y[i], 11, 8);
            rectangle(gray, x[i] - 11, y[i], x[i] - 9, i < 2 ? firstTip : secondTip);
        }
        twoRails(gray, 18, 54, firstTip);
        if (!split) twoRails(gray, 53, 88, firstTip);
        if (haveRightRails) twoRails(gray, 86, 126, secondTip);
        if (haveStaccato) oval(gray, 95, 55, 3, 3);
        oval(gray, 135, 38, 3, 3);
        if (split) oval(gray, 63, 43, 3, 3);
        if (useTrueDot) oval(gray, 81, 59, 3, 3);

        var component = Class.forName(OmrScoreInterpreter.class.getName() + "$Component");
        var ctor = component.getDeclaredConstructors()[0];
        ctor.setAccessible(true);
        var neighbors = new java.util.ArrayList<>();
        for (int i = 0; i < x.length; i++) {
            neighbors.add(ctor.newInstance(280, x[i] - 11, x[i] + 11, y[i] - 8, y[i] + 8,
                    (float) x[i], (float) y[i]));
        }
        int dotX = useTrueDot ? 81 : 95, dotY = useTrueDot ? 59 : 55;
        var dot = ctor.newInstance(29, dotX - 3, dotX + 3, dotY - 3, dotY + 3,
                (float) dotX, (float) dotY);
        var method = AugmentationDotCount.class.getDeclaredMethod("followingDetachedStaccatoInDoubleBeams",
                byte[].class, int.class, int.class, component, component, List.class, float.class);
        method.setAccessible(true);
        return (boolean) method.invoke(null, gray, WIDTH, HEIGHT, neighbors.get(1), dot, neighbors, STAFF_GAP);
    }

    private static void twoRails(byte[] gray, int left, int right, int tip) {
        rectangle(gray, left, tip - 8, right, tip);
        rectangle(gray, left, tip - 20, right, tip - 12);
    }

    private static int count(boolean haveArticulation, boolean haveContinuousBeams, boolean haveNext)
            throws Exception {
        var gray = new byte[WIDTH * HEIGHT];
        Arrays.fill(gray, (byte) 255);
        oval(gray, 59, 58, 11, 8);
        if (haveNext) {
            oval(gray, 99, 66, 11, 8);
            for (int x = 47; x <= 90; x++) {
                int tip = 116 + Math.round((x - 47) * .125f);
                if (!haveContinuousBeams && x >= 67 && x <= 72) continue;
                rectangle(gray, x, tip - 8, x, tip);
                rectangle(gray, x, tip - 20, x, tip - 12);
            }
            rectangle(gray, 87, 66, 90, 121);
        }
        rectangle(gray, 47, 58, 50, 116);
        oval(gray, 77, 51, 3, 3);
        oval(gray, 99, 49, 2, 3);
        if (haveArticulation) oval(gray, 59, 33, 3, 3);

        var component = Class.forName(OmrScoreInterpreter.class.getName() + "$Component");
        var ctor = component.getDeclaredConstructors()[0];
        ctor.setAccessible(true);
        var current = ctor.newInstance(280, 48, 70, 50, 66, 59f, 58f);
        var next = ctor.newInstance(280, 88, 110, 58, 74, 99f, 66f);
        var method = AugmentationDotCount.class.getDeclaredMethod("countAugmentationDots",
                List.class, component, float.class, byte[].class, int.class, int.class,
                boolean.class, List.class, List.class);
        method.setAccessible(true);
        return (int) method.invoke(null, List.of(), current, STAFF_GAP, gray, WIDTH, HEIGHT,
                false, List.of(), haveNext ? List.of(current, next) : List.of(current));
    }

    private static void rectangle(byte[] gray, int left, int top, int right, int bottom) {
        for (int y = top; y <= bottom; y++)
            Arrays.fill(gray, y * WIDTH + left, y * WIDTH + right + 1, (byte) 0);
    }

    private static void oval(byte[] gray, int cx, int cy, int rx, int ry) {
        for (int y = cy - ry; y <= cy + ry; y++)
            for (int x = cx - rx; x <= cx + rx; x++)
                if (Math.pow((x - cx) / (double) rx, 2) + Math.pow((y - cy) / (double) ry, 2) <= 1)
                    gray[y * WIDTH + x] = 0;
    }

    @Test
    public void returningStepNeedsIndependentDotsAndBothBeamSpans() throws Exception {
        assertEquals(0, returningStep(true, true, true, false));
        assertEquals(1, returningStep(false, true, true, false));
        assertEquals(1, returningStep(true, false, true, false));
        assertEquals(1, returningStep(true, true, false, false));
        assertEquals(1, returningStep(true, true, true, true));
        assertEquals(0, returningStep(true, true, true, false, true));
        assertEquals(1, returningStep(true, true, false, false, true));
        assertEquals(1, returningStep(true, true, true, true, true));
    }

    private static int returningStep(boolean firstMark, boolean lastMark, boolean complete, boolean augmentation)
            throws Exception {
        return returningStep(firstMark, lastMark, complete, augmentation, false);
    }

    private static int returningStep(boolean firstMark, boolean lastMark, boolean complete, boolean augmentation,
            boolean offset) throws Exception {
        var gray = new byte[WIDTH * HEIGHT];
        Arrays.fill(gray, (byte) 255);
        var component = Class.forName(OmrScoreInterpreter.class.getName() + "$Component");
        var ctor = component.getDeclaredConstructors()[0];
        ctor.setAccessible(true);
        var neighbors = new java.util.ArrayList<>();
        for (int x : new int[]{41, 74, 109}) {
            int y = x == 74 ? 72 : 64;
            oval(gray, x, y, 11, 8);
            rectangle(gray, x - 11, y, x - 9, 128);
            neighbors.add(ctor.newInstance(280, x - 11, x + 11, y - 8, y + 8, (float) x, (float) y));
        }
        if (offset) {
            rectangle(gray, 30, 120, complete ? 98 : 65, 128);
            rectangle(gray, 30, 104, complete ? 98 : 65, 112);
        } else twoRails(gray, 30, complete ? 98 : 65, 128);
        if (firstMark) oval(gray, 41, 46, 3, 3);
        if (lastMark) oval(gray, 109, 46, 3, 3);
        oval(gray, augmentation ? 61 : 74, 55, 3, 3);
        var method = AugmentationDotCount.class.getDeclaredMethod("countAugmentationDots",
                List.class, component, float.class, byte[].class, int.class, int.class,
                boolean.class, List.class, List.class);
        method.setAccessible(true);
        return (int) method.invoke(null, List.of(), neighbors.get(0), STAFF_GAP, gray, WIDTH, HEIGHT,
                false, List.of(), neighbors);
    }
    @Test
    public void upperLedgerStaccatosNeedARepeatedColumn() throws Exception {
        assertEquals(0, underLedgers(true, true, true, false, 32));
        assertEquals(1, underLedgers(false, true, true, false, 32));
        assertEquals(1, underLedgers(true, false, true, false, 32));
        assertEquals(1, underLedgers(true, true, false, false, 32));
        assertEquals(1, underLedgers(true, true, true, true, 32));
        assertEquals(1, underLedgers(true, true, true, false, 21));
    }

    private static int underLedgers(boolean mark, boolean ledgers, boolean body, boolean rule, int dx)
            throws Exception {
        var gray = new byte[WIDTH * HEIGHT];
        Arrays.fill(gray, (byte) 255);
        int cx = 37, y = 109;
        var component = Class.forName(OmrScoreInterpreter.class.getName() + "$Component");
        var ctor = component.getDeclaredConstructors()[0];
        ctor.setAccessible(true);
        var head = ctor.newInstance(250, cx - 12, cx + 12, y - 7, y + 7, (float) cx, (float) y);
        for (int x : new int[]{cx + dx, cx + dx + 30}) {
            if (x == cx + dx || mark) oval(gray, x, y, 3, 3);
            rectangle(gray, rule ? 0 : x - 2, y - 12, x + 17, y - 9);
            if (x == cx + dx || ledgers) rectangle(gray, x - 2, y - 28, x + 17, y - 25);
            if (x == cx + dx || body) oval(gray, x + 7, y - 44, 10, 7);
        }
        var method = AugmentationDotCount.class.getDeclaredMethod("countAugmentationDots",
                List.class, component, float.class, byte[].class, int.class, int.class, boolean.class);
        method.setAccessible(true);
        return (int) method.invoke(null, List.of(), head, 16f, gray, WIDTH, HEIGHT, true);
    }

    @Test public void descendingMiddleHasItsOwnHigherDot() throws Exception {
        assertEquals(true, middle(true, true, true, false));
        assertEquals(false, middle(false, true, true, false));
        assertEquals(false, middle(true, false, true, false));
        assertEquals(false, middle(true, true, false, false));
        assertEquals(false, middle(true, true, true, true));
    }

    private static boolean middle(boolean first, boolean second, boolean rails, boolean augmentation)
            throws Exception {
        var gray = new byte[WIDTH * HEIGHT];
        Arrays.fill(gray, (byte) 255);
        var component = Class.forName(OmrScoreInterpreter.class.getName() + "$Component");
        var ctor = component.getDeclaredConstructors()[0];
        ctor.setAccessible(true);
        var neighbors = new java.util.ArrayList<>();
        for (int i = 0; i < 3; i++) {
            int x = 41 + i * 33, y = 64 + 8 * i;
            oval(gray, x, y, 11, 8);
            rectangle(gray, x - 11, y, x - 9, 128);
            neighbors.add(ctor.newInstance(280, x - 11, x + 11, y - 8, y + 8, (float) x, (float) y));
        }
        twoRails(gray, 30, rails ? 98 : 65, 128);
        if (first) oval(gray, 41, 47, 3, 3);
        if (second) oval(gray, 74, 47, 3, 3);
        oval(gray, augmentation ? 94 : 106, 63, 3, 3);
        int dx = augmentation ? 94 : 106;
        Object mark = ctor.newInstance(29, dx - 3, dx + 3, 60, 66, (float) dx, 63f);
        var method = AugmentationDotCount.class.getDeclaredMethod("descendingMiddleStaccato",
                byte[].class, int.class, int.class, component, component, List.class, float.class);
        method.setAccessible(true);
        return (boolean) method.invoke(null, gray, WIDTH, HEIGHT, neighbors.get(1),
                mark, neighbors, STAFF_GAP);
    }
}
