// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.util.Arrays;
import java.util.List;
import org.junit.Test;

public class SparseOvalDividerTest {
    private static final int HEIGHT = 170;
    private static final int STAFF_TOP = 60;
    private static final int STAFF_BOTTOM = 116;
    private static final int GAP = 14;

    @Test
    public void extendedRuleRejectsOpenBodyAcrossHorizontalPixelPhases() throws Exception {
        assertTrue(borrowsRule(0, 0, true, true, false, false));
        assertTrue(borrowsRule(1, 3, true, true, false, false));
        assertTrue(borrowsRule(2, 0, true, true, false, false));
    }

    @Test
    public void finiteShaftAndSingleRasterRuleDoNotExcludeTheHead() throws Exception {
        assertFalse(borrowsRule(0, 0, false, false, false, false));
        assertFalse(borrowsRule(0, 0, true, false, false, false));
        assertFalse(borrowsRule(0, 0, false, true, false, false));
    }

    @Test
    public void independentHollowCounterAndHeadWithinAMeasureAreProtected() throws Exception {
        assertFalse(borrowsRule(0, 0, true, true, true, false));
        assertFalse(borrowsRule(0, 0, true, true, false, true));
    }

    private static boolean borrowsRule(int padLeft, int padRight, boolean originalRule,
            boolean preparedRule, boolean hollow, boolean withinBar) throws Exception {
        int width = 200 + padLeft + padRight;
        int edge = 100 + padLeft, x = edge + 8, y = 80;
        byte[] original = raster(width, edge, x, y, originalRule, hollow);
        byte[] prepared = raster(width, edge, x, y, preparedRule, false);
        float split = (withinBar ? edge + 4 : edge + 15) / (float) width;
        var measures = List.of(new MeasureRegion(.1f, edge / (float) width, .1f, .9f),
                new MeasureRegion(split, .9f, .1f, .9f));
        var staff = new OmrScoreInterpreter.Staff(STAFF_TOP, STAFF_BOTTOM, GAP);
        var type = Class.forName(OmrScoreInterpreter.class.getName() + "$Component");
        var constructor = type.getDeclaredConstructor(int.class, int.class, int.class, int.class,
                int.class, float.class, float.class);
        constructor.setAccessible(true);
        var head = constructor.newInstance(120, x - 10, x + 10, y - 8, y + 8, (float) x, (float) y);
        var proof = HeaderHeadExclusions.class.getDeclaredMethod("sparseOvalBorrowsExtendedRule",
                byte[].class, byte[].class, int.class, int.class, List.class,
                OmrScoreInterpreter.Staff.class, type, int[].class);
        proof.setAccessible(true);
        return (boolean) proof.invoke(null, original, prepared, width, HEIGHT,
                measures, staff, head, new int[] {edge - 1, y + 40, 1});
    }

    private static byte[] raster(int width, int edge, int x, int y, boolean rule, boolean hollow) {
        byte[] gray = new byte[width * HEIGHT];
        Arrays.fill(gray, (byte) 250);
        int top = rule ? STAFF_TOP - GAP : y;
        int bottom = rule ? STAFF_BOTTOM + GAP : y + 40;
        for (int yy = top; yy <= bottom; yy++) {
            gray[yy * width + edge] = 25;
            gray[yy * width + edge + 1] = 25;
        }
        for (int dy = -7; dy <= 7; dy++) {
            for (int dx = -8; dx <= 8; dx++) {
                double distance = dx * dx / 64. + dy * dy / 49.;
                if (distance <= 1 && (!hollow || distance >= .35))
                    gray[(y + dy) * width + x + dx] = (byte) (hollow ? 40 : 205);
            }
        }
        return gray;
    }

    @Test public void twoRulesBetweenVerticalMarksCannotAloneProveAHollowHead() throws Exception {
        int w = 100, h = 80;
        byte[] labels = new byte[w * h], paper = new byte[w * h];
        Arrays.fill(paper, (byte) 255);
        for (int y : new int[]{32, 44}) Arrays.fill(paper, y * w, y * w + w, (byte) 0);
        for (int y = 15; y < 60; y++) paper[y * w + 43] = 0;
        for (int y = 31; y <= 45; y++) paper[y * w + 56 - Math.abs(y - 38) / 4] = 0;
        var type = Class.forName(OmrScoreInterpreter.class.getName() + "$Component");
        var ctor = type.getDeclaredConstructor(int.class, int.class, int.class, int.class,
                int.class, float.class, float.class);
        ctor.setAccessible(true);
        var head = ctor.newInstance(50, 42, 58, 31, 45, 50f, 38f);
        var proof = HollowChordRecovery.class.getDeclaredMethod("ruleOnlySparsePocket",
                byte[].class, byte[].class, byte[].class, int.class, int.class, type, float.class);
        proof.setAccessible(true);
        assertTrue((boolean) proof.invoke(null, labels, paper, paper.clone(), w, h, head, 12f));
        assertFalse((boolean) proof.invoke(null, labels, paper, paper, w, h, head, 12f));
        byte[] rim = paper.clone();
        for (int y : new int[]{33, 43}) Arrays.fill(rim, y * w + 47, y * w + 54, (byte) 0);
        assertFalse((boolean) proof.invoke(null, labels, paper, rim, w, h, head, 12f));
        assertFalse((boolean) proof.invoke(null, labels, rim, paper, w, h, head, 12f));
        byte[] clipped = paper.clone();
        Arrays.fill(clipped, 32 * w + 59, 32 * w + 71, (byte) 255);
        assertFalse((boolean) proof.invoke(null, labels, paper, clipped, w, h, head, 12f));
        // Fading may leave the source just above the prepared ink cutoff.
        byte[] faded = paper.clone();
        Arrays.fill(faded, 32 * w, 33 * w, (byte) 205);
        Arrays.fill(faded, 44 * w, 45 * w, (byte) 190);
        assertFalse((boolean) proof.invoke(null, labels, paper, faded, w, h, head, 12f));
        labels[33 * w + 50] = labels[44 * w + 50] = OmrMeasurePostProcessor.STAFF;
        assertTrue((boolean) proof.invoke(null, labels, paper, faded, w, h, head, 12f));
        byte[] shaded = faded.clone();
        shaded[38 * w + 50] = (byte) 214;
        assertFalse((boolean) proof.invoke(null, labels, paper, shaded, w, h, head, 12f));
        byte[] curved = faded.clone();
        Arrays.fill(curved, 32 * w + 48, 32 * w + 52, (byte) 194);
        assertFalse((boolean) proof.invoke(null, labels, paper, curved, w, h, head, 12f));
        assertFalse((boolean) proof.invoke(null, labels, clipped, faded, w, h, head, 12f));
        labels[w * 37 + 43] = OmrMeasurePostProcessor.NOTEHEAD;
        assertFalse((boolean) proof.invoke(null, labels, paper, paper.clone(), w, h, head, 12f));
    }
}
