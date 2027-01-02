// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.Arrays;
import org.junit.Test;
import static org.junit.Assert.*;

public class DetachedWordHeadTest {
    @Test public void requiresCompleteUnevenLettersAcrossTheStaffMargin() {
        byte[] ink = new byte[160 * 120];
        Arrays.fill(ink, (byte) 255);
        for (int x : new int[]{35, 50, 65, 80, 95}) {
            for (int y = 65; y < 78; y++) Arrays.fill(ink, y * 160 + x, y * 160 + x + 10, (byte) 0);
        }
        assertFalse(FragmentedHeadRecovery.detachedWordInk(ink, 160, 120, 68, 70, 48, 16));
        for (int y = 58; y < 65; y++) Arrays.fill(ink, y * 160 + 65, y * 160 + 69, (byte) 0);
        assertTrue(FragmentedHeadRecovery.detachedWordInk(ink, 160, 120, 68, 70, 48, 16));
        byte[] clean = ink.clone();
        assertTrue(FragmentedHeadRecovery.measuredMarginWord(ink, clean, 160, 120, 68, 70, 158, 14));
        assertFalse(FragmentedHeadRecovery.measuredMarginWord(ink, clean, 160, 120, 68, 70, 125, 14));
        for (int y = 14; y < 58; y++) ink[y * 160 + 65] = 0;
        assertFalse(FragmentedHeadRecovery.measuredMarginWord(ink, clean, 160, 120, 68, 70, 158, 14));
        assertFalse(FragmentedHeadRecovery.detachedWordInk(ink, 160, 120, 68, 70, 48, 16));
    }

    private static byte[] word(boolean descender, boolean stem) {
        byte[] ink = new byte[240 * 160];
        Arrays.fill(ink, (byte) 255);
        for (int y = 84; y < 100; y++) {
            Arrays.fill(ink, y * 240 + 68, y * 240 + 148, (byte) 130);
            for (int x : new int[]{68, 96, 124})
                Arrays.fill(ink, y * 240 + x, y * 240 + x + 24, (byte) 45);
        }
        if (descender)
            for (int y = 100; y < 112; y++) Arrays.fill(ink, y * 240 + 69, y * 240 + 79, (byte) 50);
        if (stem) for (int y = 22; y < 84; y++) ink[y * 240 + 69] = 125;
        return ink;
    }

    @Test public void blurredWordNeedsCompleteAlignedLetterGroups() {
        assertTrue(FragmentedHeadRecovery.joinedWordCore(word(true, false), 240, 160, 78, 92, 54, 16));
        assertFalse(FragmentedHeadRecovery.joinedWordCore(word(true, true), 240, 160, 78, 92, 54, 16));
        assertFalse(FragmentedHeadRecovery.joinedWordCore(word(false, false), 240, 160, 78, 92, 54, 16));
        assertFalse(FragmentedHeadRecovery.joinedWordCore(word(true, false), 240, 160, 94, 92, 54, 16));
        byte[] merged = word(true, false);
        for (int y = 84; y < 100; y++) Arrays.fill(merged, y * 240 + 92, y * 240 + 96, (byte) 40);
        assertFalse(FragmentedHeadRecovery.joinedWordCore(merged, 240, 160, 78, 92, 54, 16));
    }

    @Test public void onlyCorrectedInkMayRetryAWeakBridge() {
        byte[] clear = word(true, false), bridged = clear.clone();
        for (int y = 84; y < 100; y++) Arrays.fill(bridged, y * 240 + 92, y * 240 + 96, (byte) 92);
        assertFalse(FragmentedHeadRecovery.joinedWordCore(bridged, 240, 160, 78, 92, 54, 16));
        assertTrue(FragmentedHeadRecovery.joinedWordPair(clear, bridged, 240, 160, 78, 92, 54, 16));
        assertFalse(FragmentedHeadRecovery.joinedWordPair(bridged, clear, 240, 160, 78, 92, 54, 16));
        assertFalse(FragmentedHeadRecovery.joinedWordPair(clear, word(true, true), 240, 160, 78, 92, 54, 16));
        assertFalse(FragmentedHeadRecovery.joinedWordPair(clear, word(false, false), 240, 160, 78, 92, 54, 16));
        for (int y = 84; y < 100; y++) Arrays.fill(bridged, y * 240 + 92, y * 240 + 96, (byte) 60);
        assertFalse(FragmentedHeadRecovery.joinedWordPair(clear, bridged, 240, 160, 78, 92, 54, 16));
    }

    @Test public void shortDirectionNeedsTheIsolatedWordAndItsDetachedDot() {
        byte[] gray = new byte[120 * 100];
        Arrays.fill(gray, (byte) 255);
        for (int y = 30; y < 56; y++) {
            Arrays.fill(gray, y * 120 + 40, y * 120 + (y < 39 ? 48 : 65), (byte) 0);
            if (y >= 39 && y < 54) Arrays.fill(gray, y * 120 + 67, y * 120 + 80, (byte) 0);
        }
        byte[] source = gray.clone();
        for (int y = 41; y < 49; y++) Arrays.fill(source, y * 120 + 64, y * 120 + 68, (byte) 0);
        assertFalse(FragmentedHeadRecovery.dottedDirection(gray, source, 120, 100, 59, 45, 12));
        for (int y = 31; y < 36; y++) Arrays.fill(gray, y * 120 + 62, y * 120 + 67, (byte) 0);
        assertTrue(FragmentedHeadRecovery.dottedDirection(gray, source, 120, 100, 59, 45, 12));
        assertFalse(FragmentedHeadRecovery.dottedDirection(gray, source, 120, 100, 59, 65, 12));
        for (int y = 55; y < 90; y++) source[y * 120 + 60] = 0;
        assertFalse(FragmentedHeadRecovery.dottedDirection(gray, source, 120, 100, 59, 45, 12));
    }
    @Test public void stemlessJoinedSpecksNeedBothLobesAndClearMargins() {
        byte[] p = new byte[120 * 100];
        Arrays.fill(p, (byte)255);
        for (int y = 39; y <= 51; y++) Arrays.fill(p, y*120+39, y*120+48, (byte)35);
        for (int y = 44; y <= 55; y++) Arrays.fill(p, y*120+55, y*120+67, (byte)35);
        p[44*120+35] = 0;
        byte[] separate = p.clone();
        for (int y = 47; y <= 49; y++) Arrays.fill(p, y*120+48, y*120+55, (byte)80);
        assertTrue(FragmentedHeadRecovery.detachedInkPair(p, p.clone(), 120, 100, 60, 50, 15));
        assertFalse(FragmentedHeadRecovery.detachedInkPair(p, separate, 120, 100, 60, 50, 15));
        Arrays.fill(p, 50*120+30, 50*120+74, (byte)30);
        assertFalse(FragmentedHeadRecovery.detachedInkPair(p, p.clone(), 120, 100, 60, 50, 15));
    }
}
