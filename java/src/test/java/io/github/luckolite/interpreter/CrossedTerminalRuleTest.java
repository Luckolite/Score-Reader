// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.Arrays;
import org.junit.Test;
import static org.junit.Assert.*;

public class CrossedTerminalRuleTest {
    private static final int W = 140, X = 70, TIP = 52;
    private final byte[] raw = new byte[W * W], gray = new byte[W * W], labels = new byte[W * W];
    private final ObservedStaffRuleFringe.Observation frame = new ObservedStaffRuleFringe.Observation();

    private void ink(int dx, int offset, int height, byte label) {
        for (int y = TIP + offset; y < TIP + offset + height; y++) {
            int i = y * W + X + dx;
            labels[i] = label;
            raw[i] = 45;
            gray[i] = 30;
        }
    }

    private int count() {
        return ObservedStaffRuleFringe.withoutPreparationFringes(labels, gray, raw, W, W, 13, frame, 2);
    }

    private void draw(int side) {
        Arrays.fill(raw, (byte) 216);
        Arrays.fill(gray, (byte) 232);
        Arrays.fill(labels, (byte) 0);
        frame.frame(X, TIP, true, TIP, TIP + 24, X - 16, X + 16, 6, true);
        frame.bands.clear();
        frame.row(TIP - 1, true);
        frame.row(TIP, false);
        for (int x = -18; x <= 18; x++) {
            int rise = x < 0 ? 0 : 1;
            ink(x, 16 + rise, 3, OmrMeasurePostProcessor.STAFF);
            if (x * side > 0) ink(x, 0, 7, OmrMeasurePostProcessor.SYMBOL);
            else ink(x, 3 + rise, 3, OmrMeasurePostProcessor.STAFF);
        }
        ink(0, 0, 34, OmrMeasurePostProcessor.STEM_OR_REST);
    }

    @Test public void followsTheRuleAcrossBothTerminalDirections() {
        draw(-1);
        assertEquals(1, count());
        draw(1);
        assertEquals(1, count());
    }

    @Test public void shortHookAndIndependentSecondBeamRemain() {
        draw(-1);
        ink(-7, 12, 6, OmrMeasurePostProcessor.SYMBOL);
        assertEquals(2, count());
        draw(1);
        for (int x = 1; x < 18; x++) ink(x, 13, 7, OmrMeasurePostProcessor.SYMBOL);
        assertEquals(2, count());
    }

    @Test public void independentBandOrMissingShaftIsProtected() {
        draw(1);
        frame.row(TIP + 16, true);
        assertEquals(2, count());
        draw(1);
        raw[(TIP + 11) * W + X] = (byte) 230;
        assertEquals(2, count());
    }

    @Test public void requiresBothPhysicalRuleWingsAndSingleTerminal() {
        draw(1);
        for (int y = TIP + 14; y < TIP + 21; y++) gray[y * W + X - 9] = (byte) 230;
        assertEquals(2, count());
        draw(-1);
        for (int x = 1; x <= 18; x++) ink(x, 0, 7, OmrMeasurePostProcessor.SYMBOL);
        assertEquals(2, count());
    }
}
