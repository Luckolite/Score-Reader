// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.Arrays;
import org.junit.Test;
import static org.junit.Assert.*;

public class StaffSymbolOverlapTest {
    @Test public void aBottomRuleNeedsAnExtendedMarkWithoutARealShaft() {
        byte[] ink = new byte[160 * 160], labels = new byte[ink.length];
        Arrays.fill(ink, (byte) 255);
        Arrays.fill(ink, 80 * 160 + 40, 80 * 160 + 120, (byte)0);
        Arrays.fill(labels, 80 * 160 + 40, 80 * 160 + 120, OmrMeasurePostProcessor.STAFF);
        assertFalse(OmrScoreInterpreter.bottomRuleInk(labels, ink, ink, 160, 160, 80, 80, 16));
        Arrays.fill(labels, 80 * 160 + 40, 80 * 160 + 120, OmrMeasurePostProcessor.SYMBOL);
        assertTrue(OmrScoreInterpreter.bottomRuleInk(labels, ink, ink, 160, 160, 80, 80, 16));
        for (int y = 48; y <= 95; y++) ink[y * 160 + 72] = 0;
        assertFalse(OmrScoreInterpreter.bottomRuleInk(labels, ink, ink, 160, 160, 80, 80, 16));
    }

    @Test public void requireLabelAndTwoIndependentShaftsForASymbolDyad() {
        byte[] ink = new byte[160 * 160], labels = new byte[ink.length];
        Arrays.fill(ink, (byte) 255);
        for (int y = 80; y <= 106; y++) labels[y*160+72] = OmrMeasurePostProcessor.STEM_OR_REST;
        byte[] raw = ink.clone();
        for (int y = 80; y <= 106; y++) ink[y*160+72] = 0;
        assertFalse(OmrScoreInterpreter.dyadShaft(labels, ink, raw, 160, 160, 80, 80, 16));
        assertTrue(OmrScoreInterpreter.dyadShaft(labels, ink, ink.clone(), 160, 160, 80, 80, 16));
        assertFalse(OmrScoreInterpreter.dyadShaft(new byte[ink.length], ink, ink, 160, 160, 80, 80, 16));
    }
}
