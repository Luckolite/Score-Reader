// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.util.Arrays;
import org.junit.Test;

public final class InnerLedgerStemStrokeTest {
    private static final int W = 220, H = 280, X = 110, BOTTOM = 166, INNER = 184, OUTER = 203;
    private static final float GAP = 16;

    @Test
    public void twoShortLedgersAndTheStaffOwnTheHorizontalStroke() throws Exception {
        var image = ink();
        assertTrue(owns(image, image.clone()));
    }

    @Test
    public void anActualSlashKeepsItsInkEvenOnThisStem() throws Exception {
        var original = ink();
        var slash = original.clone();
        box(slash, X - 17, INNER - 2, X + 17, INNER + 2, 255);
        for (int x = X - 15; x <= X + 15; x++) {
            int y = INNER - Math.round((x - X) * .29f);
            box(slash, x, y - 2, x, y + 2, 0);
        }
        assertFalse(owns(original, slash));
        assertFalse(owns(slash, original));
    }

    @Test
    public void missingOuterLedgerOrStaffCannotCancelAStroke() throws Exception {
        var original = ink();
        var noOuter = original.clone();
        box(noOuter, X - 18, OUTER - 2, X - 11, OUTER + 2, 255);
        box(noOuter, X + 11, OUTER - 2, X + 18, OUTER + 2, 255);
        assertFalse(owns(original, noOuter));
        var noStaff = original.clone();
        box(noStaff, 20, BOTTOM - 2, 200, BOTTOM + 2, 255);
        assertFalse(owns(noStaff, original));
    }

    @Test
    public void aThinStaffRuleOwnsTheCrossingUnlessItAlsoCarriesASlash() {
        int row = BOTTOM - 2 * (int) GAP;
        byte[] original = new byte[W * H];
        Arrays.fill(original, (byte) 255);
        box(original, 20, row - 1, 200, row + 1, 0);
        box(original, X, row - 28, X, row + 27, 0);
        assertTrue(StemStrokeEvidence.narrowContinuousRule(original, W, H, X, row, GAP));
        byte[] slash = original.clone();
        for (int x = X - 16; x <= X + 16; x++) {
            int y = row - Math.round((x - X) * .29f);
            box(slash, x, y - 2, x, y + 2, 0);
        }
        assertFalse(StemStrokeEvidence.narrowContinuousRule(slash, W, H, X, row, GAP));
    }

    private static boolean owns(byte[] prepared, byte[] original) throws Exception {
        var type = Class.forName(OmrScoreInterpreter.class.getName() + "$Component");
        var ctor = type.getDeclaredConstructor(int.class, int.class, int.class, int.class, int.class,
                float.class, float.class);
        ctor.setAccessible(true);
        var head = ctor.newInstance(240, X - 10, X + 10, OUTER - 8, OUTER + 8, (float) X, (float) OUTER);
        var helper = TremoloStrokeEvidence.class.getDeclaredMethod("innerLedgerOwnsStemStroke",
                byte[].class, byte[].class, int.class, int.class, type, float.class, float.class, int.class);
        helper.setAccessible(true);
        return (boolean) helper.invoke(null, prepared, original, W, H, head, (float) BOTTOM, GAP, INNER);
    }

    private static byte[] ink() {
        var ink = new byte[W * H];
        Arrays.fill(ink, (byte) 255);
        for (int y = BOTTOM; y >= BOTTOM - 4 * GAP; y -= (int) GAP)
            box(ink, 20, y - 1, 200, y + 1, 0);
        box(ink, X - 16, INNER - 2, X + 16, INNER + 2, 0);
        box(ink, X - 16, OUTER - 1, X + 16, OUTER + 1, 0);
        box(ink, X + 8, BOTTOM - 50, X + 9, OUTER, 0);
        for (int dy = -8; dy <= 8; dy++)
            for (int dx = -10; dx <= 10; dx++)
                if (dx * dx / 100.0 + (dy + .22 * dx) * (dy + .22 * dx) / 49 <= 1)
                    ink[(OUTER + dy) * W + X + dx] = 0;
        return ink;
    }

    private static void box(byte[] ink, int left, int top, int right, int bottom, int tone) {
        for (int y = top; y <= bottom; y++)
            Arrays.fill(ink, y * W + left, y * W + right + 1, (byte) tone);
    }

    @Test public void stopsAtTheFirstBareStemWhenAnotherFacesIt() {
        for (int dir : new int[] {-1, 1}) {
            byte[] ink = new byte[W * H], labels = new byte[W * H];
            Arrays.fill(ink, (byte) 255);
            int head = H / 2;
            for (int d = 0; d <= 74; d++) {
                if (d > 34 && d < 54) continue;
                int row = head + d * dir;
                ink[row * W + X] = 0;
                labels[row * W + X] = OmrMeasurePostProcessor.STEM_OR_REST;
            }
            int tip = head + 34 * dir, end = head + 74 * dir;
            int headX = X + 9 * dir;
            assertTrue(StemStrokeEvidence.nearerBareTip(labels, ink, W, H, X, end,
                    headX, head, dir < 0, 16) == tip);
            assertTrue(StemStrokeEvidence.nearerBareTip(labels, ink, W, H, X, end,
                    X - 9 * dir, head, dir < 0, 16) == end);
            int middle = (head + 44 * dir) * W + X;
            labels[middle] = OmrMeasurePostProcessor.STEM_OR_REST;
            assertTrue(StemStrokeEvidence.nearerBareTip(labels, ink, W, H, X, end,
                    headX, head, dir < 0, 16) == end);
            labels[middle] = 0;
            ink[middle] = 0;
            assertTrue(StemStrokeEvidence.nearerBareTip(labels, ink, W, H, X, end,
                    headX, head, dir < 0, 16) == end);
            ink[middle] = (byte) 255;
            Arrays.fill(ink, tip * W + X, tip * W + X + 20, (byte) 0);
            assertTrue(StemStrokeEvidence.nearerBareTip(labels, ink, W, H, X, end,
                    headX, head, dir < 0, 16) == end);
        }
    }
}
