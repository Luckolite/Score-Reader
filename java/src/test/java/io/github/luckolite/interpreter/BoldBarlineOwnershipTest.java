// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.Arrays;
import org.junit.Test;
import static org.junit.Assert.*;

public final class BoldBarlineOwnershipTest {
    private static final int W = 224, H = 270, X = 112;
    private static final int[] UPPER = {45, 59, 73, 87, 101};
    private static final int[] LOWER = {153, 167, 181, 195, 209};
    private static final float GAP = 14;

    @Test
    public void fullHeightBoldRuleCanSurviveAnInkFlaw() {
        byte[] page = paper(UPPER);
        line(page, X - 2, X + 3, 45, 101);
        line(page, X + 4, X + 11, 53, 54);
        assertTrue(provesSingle(page));
    }

    @Test
    public void stemsDoNotProveTheSameFiniteRule() {
        byte[] stem = paper(UPPER);
        line(stem, X, X + 1, 45, 101);
        assertFalse(provesSingle(stem));
        byte[] protruding = paper(UPPER);
        line(protruding, X - 2, X + 3, 45, 120);
        assertFalse(provesSingle(protruding));
    }

    @Test
    public void sharedInkMustCrossBothStavesOnTheSameAxis() {
        byte[] connected = paper(UPPER, LOWER);
        line(connected, X - 2, X + 3, 45, 209);
        line(connected, X + 4, X + 13, 110, 117);
        assertTrue(provesShared(connected));
        for (int y = 123; y < 129; y++)
            Arrays.fill(connected, y * W + X - 2, y * W + X + 4, (byte) 240);
        assertFalse(provesShared(connected));
    }

    @Test
    public void partialBarLabelNeedsAFiniteRuleInBothRasters() {
        byte[] source = paper(UPPER);
        byte[] prepared = source.clone();
        byte[] labels = new byte[W * H];
        line(source, X, X + 1, UPPER[0], UPPER[4]);
        line(prepared, X, X + 1, UPPER[0], UPPER[4]);
        for (int y = UPPER[0]; y <= UPPER[2] + 8; y++)
            labels[y * W + X] = OmrMeasurePostProcessor.STEM_OR_REST;
        assertTrue(provesPartial(labels, prepared, source));
        assertFalse(provesPartial(labels, prepared, paper(UPPER)));
        assertFalse(provesPartial(labels, paper(UPPER), source));
        assertFalse(provesPartial(new byte[labels.length], prepared, source));
        line(source, X - 1, X + 2, UPPER[4], UPPER[4] + 18);
        assertFalse(provesPartial(labels, prepared, source));
    }

    @Test
    public void signatureLabelCanBelongToAFiniteBarline() {
        byte[] source = paper(UPPER);
        byte[] prepared = source.clone();
        byte[] labels = new byte[W * H];
        line(source, X - 1, X, UPPER[0], UPPER[4]);
        line(prepared, X, X + 1, UPPER[0], UPPER[4]);
        for (int y = UPPER[0]; y <= UPPER[4]; y++)
            labels[y * W + X] = y < UPPER[1]
                    ? OmrMeasurePostProcessor.STEM_OR_REST : OmrMeasurePostProcessor.CLEF_OR_KEY;
        assertTrue(provesPartial(labels, prepared, source));
        assertFalse(provesPartial(labels, prepared, paper(UPPER)));
        assertFalse(provesPartial(labels, paper(UPPER), source));
    }

    @Test
    public void attachedHeadMustHaveSourceOrSemanticSupport() {
        byte[] source = paper(UPPER);
        line(source, X - 2, X + 2, UPPER[0], UPPER[4]);
        byte[] prepared = source.clone();
        byte[] labels = new byte[W * H];
        for (int y = UPPER[0]; y <= UPPER[4]; y++) labels[y * W + X] = OmrMeasurePostProcessor.STEM_OR_REST;
        for (int y = 56; y <= 68; y++) {
            int reach = (int) Math.round(10 * Math.sqrt(1 - Math.pow((y - 62) / 6.0, 2)));
            line(prepared, X - 8 - reach, X - 8 + reach, y, y);
        }
        assertTrue(ClosedHeadBarlineGuard.attached(prepared, W, H, X, UPPER[0], UPPER[4], GAP));
        assertTrue(provesPartial(labels, prepared, source));
        assertFalse(provesPartial(labels, prepared, prepared.clone()));
        labels[62 * W + X - 4] = OmrMeasurePostProcessor.NOTEHEAD;
        assertFalse(provesPartial(labels, prepared, source));
    }

    private static boolean provesPartial(byte[] labels, byte[] prepared, byte[] source) {
        return OmrMeasurePostProcessor.corroboratedPartialDivider(
                labels, prepared, source, W, H, X, UPPER, GAP);
    }

    private static boolean provesSingle(byte[] page) {
        return FiniteBarlineEvidence.provesBoldFiniteRule(page, W, H, X, UPPER, GAP, 0);
    }

    private static boolean provesShared(byte[] page) {
        return FiniteBarlineEvidence.provesBoldSharedRule(page, W, H, X, GAP,
                new float[] {45, 59, 73, 87, 101}, new float[] {153, 167, 181, 195, 209});
    }

    private static byte[] paper(int[]... staffs) {
        byte[] pixels = new byte[W * H];
        Arrays.fill(pixels, (byte) 240);
        for (var staff : staffs)
            for (int y : staff) line(pixels, 20, W - 20, y, y);
        return pixels;
    }

    private static void line(byte[] page, int left, int right, int top, int bottom) {
        for (int y = top; y <= bottom; y++)
            Arrays.fill(page, y * W + left, y * W + right + 1, (byte) 40);
    }
}
