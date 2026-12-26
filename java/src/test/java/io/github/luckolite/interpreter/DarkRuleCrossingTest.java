// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import static org.junit.Assert.assertEquals;

import java.util.Arrays;
import org.junit.Test;

public class DarkRuleCrossingTest {
    private static final int W = 180, X = 90, TIP = 86;
    private final byte[] labels = new byte[W * W];
    private final byte[] gray = new byte[labels.length];
    private final byte[] raw = new byte[labels.length];
    private final ObservedStaffRuleFringe.Observation frame = new ObservedStaffRuleFringe.Observation();

    private void mark(int left, int right, int y, byte label, int shade) {
        for (int dx = left; dx <= right; dx++) {
            int at = y * W + X + dx;
            labels[at] = label;
            raw[at] = (byte) shade;
            gray[at] = (byte) Math.max(0, shade - 45);
        }
    }

    private void staff(int y) {
        for (int dy = -1; dy <= 1; dy++)
            mark(-30, 30, y + dy, OmrMeasurePostProcessor.STAFF, dy == 0 ? 145 : 166);
    }

    private void scene(boolean up) {
        Arrays.fill(raw, (byte) 240);
        Arrays.fill(gray, (byte) 230);
        Arrays.fill(labels, (byte) 0);
        frame.bands.clear();
        frame.frame(X, TIP, up, TIP - 32, TIP + 32, X - 19, X + 19, 14, up);
        if (up) {
            staff(TIP + 26);
            for (int d = 0; d < 37; d++) mark(-1, 1, TIP + d, OmrMeasurePostProcessor.STEM_OR_REST, 110);
            for (int d = 2; d <= 8; d++) {
                mark(-28, -2, TIP + d, OmrMeasurePostProcessor.SYMBOL, 60);
                frame.row(TIP + d, d == 2);
            }
        } else {
            staff(TIP);
            staff(TIP - 16);
            for (int d = 0; d < 34; d++) mark(-1, 1, TIP - d, OmrMeasurePostProcessor.STEM_OR_REST, 110);
            frame.row(TIP - 17, true);
        }
    }

    private int count(int proposed) {
        return ObservedStaffRuleFringe.withoutPreparationFringes(
                labels, gray, raw, W, W, 16, frame, proposed);
    }

    @Test public void oneOrTwoRuleFringesAlongBareShaft() {
        scene(false);
        assertEquals(0, count(1));
        frame.row(TIP - 1, true);
        assertEquals(0, count(2));
    }

    @Test public void requiresTwoIndependentRulesAndContinuousShaft() {
        scene(false);
        for (int d = -1; d <= 1; d++) mark(-30, 30, TIP + d, (byte) 0, 235);
        assertEquals(1, count(1));
        scene(false);
        mark(-1, 1, TIP - 6, (byte) 0, 240);
        assertEquals(1, count(1));
    }

    @Test public void secondStrokeOrSymbolOverridesRuleProof() {
        scene(true);
        assertEquals(1, count(2));
        mark(-16, -2, TIP + 25, OmrMeasurePostProcessor.SYMBOL, 150);
        assertEquals(2, count(2));
        scene(true);
        mark(-8, -2, TIP + 21, OmrMeasurePostProcessor.STAFF, 95);
        assertEquals(2, count(2));
    }

    @Test public void twoSidedRailAndLostPrimaryRemainUnresolved() {
        scene(true);
        for (int d = 2; d <= 8; d++) mark(2, 28, TIP + d, OmrMeasurePostProcessor.SYMBOL, 70);
        assertEquals(2, count(2));
        scene(true);
        for (int d = 2; d <= 8; d++) mark(-28, -2, TIP + d, (byte) 0, 235);
        assertEquals(2, count(2));
    }
}
