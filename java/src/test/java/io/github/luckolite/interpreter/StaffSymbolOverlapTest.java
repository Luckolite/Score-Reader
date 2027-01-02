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
        assertFalse(DoubleBarAccidentals.bottomRuleInk(labels, ink, ink, 160, 160, 80, 80, 16));
        Arrays.fill(labels, 80 * 160 + 40, 80 * 160 + 120, OmrMeasurePostProcessor.SYMBOL);
        assertTrue(DoubleBarAccidentals.bottomRuleInk(labels, ink, ink, 160, 160, 80, 80, 16));
        for (int y = 48; y <= 95; y++) ink[y * 160 + 72] = 0;
        assertFalse(DoubleBarAccidentals.bottomRuleInk(labels, ink, ink, 160, 160, 80, 80, 16));
    }

    @Test public void requireLabelAndTwoIndependentShaftsForASymbolDyad() {
        byte[] ink = new byte[160 * 160], labels = new byte[ink.length];
        Arrays.fill(ink, (byte) 255);
        for (int y = 80; y <= 106; y++) labels[y*160+72] = OmrMeasurePostProcessor.STEM_OR_REST;
        byte[] raw = ink.clone();
        for (int y = 80; y <= 106; y++) ink[y*160+72] = 0;
        assertFalse(FragmentedHeadRecovery.dyadShaft(labels, ink, raw, 160, 160, 80, 80, 16));
        assertTrue(FragmentedHeadRecovery.dyadShaft(labels, ink, ink.clone(), 160, 160, 80, 80, 16));
        assertFalse(FragmentedHeadRecovery.dyadShaft(new byte[ink.length], ink, ink, 160, 160, 80, 80, 16));
    }

    @Test public void narrowBassMemberNeedsGlyphCoreAndAContinuingLabelledShaftInBothViews() {
        int w = 160;
        byte[] ink = new byte[w * w], labels = new byte[ink.length];
        Arrays.fill(ink, (byte) 255);
        for (int y = 76; y <= 84; y++) {
            Arrays.fill(ink, y * w + 75, y * w + 86, (byte) 30);
            Arrays.fill(labels, y * w + 75, y * w + 86, OmrMeasurePostProcessor.SYMBOL);
        }
        byte[] noShaft = ink.clone(), noLabel = labels.clone();
        for (int y = 85; y <= 102; y++) {
            ink[y * w + 78] = 40;
            labels[y * w + 78] = OmrMeasurePostProcessor.STEM_OR_REST;
        }
        byte[] raw = ink.clone();
        assertTrue(FragmentedHeadRecovery.stackFootInk(labels, ink, raw, w, w, 80, 80, 14));
        assertFalse(FragmentedHeadRecovery.stackFootInk(labels, ink, noShaft, w, w, 80, 80, 14));
        assertFalse(FragmentedHeadRecovery.stackFootInk(labels, noShaft, ink, w, w, 80, 80, 14));
        assertFalse(FragmentedHeadRecovery.stackFootInk(noLabel, ink, raw, w, w, 80, 80, 14));
        assertFalse(FragmentedHeadRecovery.stackFootInk(labels, ink, ink, w, w, 80, 80, 14));
        assertFalse(FragmentedHeadRecovery.stackFootInk(labels, ink, raw, w, w, 0, 80, 14));
        assertFalse(FragmentedHeadRecovery.stackFootInk(labels, ink, raw, w, w, 80, 145, 14));
        for (int y = 85; y <= 102; y++) Arrays.fill(raw, y * w + 72, y * w + 85, (byte) 30);
        assertFalse(FragmentedHeadRecovery.stackFootInk(labels, ink, raw, w, w, 80, 80, 14));
        Arrays.fill(labels, 0, 85 * w, (byte) 0);
        assertFalse(FragmentedHeadRecovery.stackFootInk(labels, ink, ink.clone(), w, w, 80, 80, 14));
    }

    @Test public void bassStackRecoveryRequiresThreePartnersAndCannotAddTheSameHeadTwice()
            throws ReflectiveOperationException {
        var component = Class.forName(OmrScoreInterpreter.class.getName() + "$Component")
                .getDeclaredConstructor(int.class, int.class, int.class, int.class, int.class, float.class, float.class);
        component.setAccessible(true);
        var recover = FragmentedHeadRecovery.class.getDeclaredMethod("recoverSymbolDyads",
                java.util.List.class, java.util.List.class, java.util.List.class, byte[].class, byte[].class,
                byte[].class, int.class, int.class, java.util.List.class);
        recover.setAccessible(true);
        int w = 160;
        byte[] ink = new byte[w * w], labels = new byte[ink.length];
        Arrays.fill(ink, (byte) 255);
        var staff = new OmrScoreInterpreter.Staff(24, 80, 14);
        staff.index = 1;
        staff.count = 2;
        var partners = new java.util.ArrayList<Object>();
        for (int y : new int[]{38, 52, 66, 80}) {
            for (int row = y - 5; row <= y + 5; row++) {
                Arrays.fill(ink, row * w + 75, row * w + 86, (byte) 30);
                Arrays.fill(labels, row * w + 75, row * w + 86,
                        y == 80 ? OmrMeasurePostProcessor.SYMBOL : OmrMeasurePostProcessor.NOTEHEAD);
            }
            partners.add(component.newInstance(121, 75, 85, y - 5, y + 5, 80f, (float) y));
        }
        for (int row = 86; row <= 105; row++) {
            ink[row * w + 78] = 30;
            labels[row * w + 78] = OmrMeasurePostProcessor.STEM_OR_REST;
        }
        var symbol = java.util.List.of(partners.remove(3));
        var added = new java.util.ArrayList<Object>();
        var first = partners.remove(0);
        var staffList = java.util.List.of(staff);
        var raw = ink.clone();
        recover.invoke(null, symbol, partners, staffList, labels, ink, raw, w, w, added);
        assertTrue(added.isEmpty());
        partners.add(first);
        recover.invoke(null, symbol, partners, staffList, labels, ink, raw, w, w, added);
        assertEquals(symbol, added);
        recover.invoke(null, symbol, partners, staffList, labels, ink, raw, w, w, added);
        assertEquals(symbol, added);
        assertEquals(4, partners.size());
    }
}
