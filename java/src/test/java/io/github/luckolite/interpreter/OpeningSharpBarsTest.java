// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;
import org.junit.Test;
import static org.junit.Assert.*;
public class OpeningSharpBarsTest {
    @Test public void blurredSharpRequiresBothPitchesAndTheMatchingMeter() {
        int w = 200, h = 260, gap = 16;
        byte[] gray = new byte[w * h], labels = new byte[w * h];
        java.util.Arrays.fill(gray, (byte) 245);
        var upper = new OmrScoreInterpreter.Staff(48, 112, gap);
        var lower = new OmrScoreInterpreter.Staff(160, 224, gap);
        for (int y : new int[]{48, 176}) {
            for (int side : new int[]{-1, 1}) {
                for (int dx = -7; dx <= 7; dx++) {
                    int mid = (y + side * 8 - Math.round(dx * .45f)) * w + 80 + dx;
                    for (int dy = -3; dy <= 3; dy++) {
                        gray[mid + w * dy] = 47;
                        labels[mid + w * dy] = OmrMeasurePostProcessor.CLEF_OR_KEY;
                    }
                }
            }
        }
        assertTrue(OmrScoreInterpreter.matchingSharpBars(labels, gray, gray.clone(), w, h, upper, lower, 76));
        assertFalse(OmrScoreInterpreter.matchingSharpBars(labels, gray, gray.clone(), w, h, upper, lower, 60));
        assertFalse(OmrScoreInterpreter.pairedSharpMeterInk(labels, gray, gray.clone(), w, h, upper, lower, 60));
        for (int top : new int[]{48, 160})
            for (int row = 0; row < 64; row++)
                for (int col = 98; col < 118; col++)
                    if (col >= 108 && col <= 115 || row % 32 > 14 && row % 32 < 21)
                        gray[(top + row) * w + col] = 47;
        assertTrue(OmrScoreInterpreter.pairedSharpMeterInk(labels, gray, gray.clone(), w, h, upper, lower, 60));
        upper.count = lower.count = 2;
        lower.index = 1;
        var bars = java.util.List.of(new MeasureRegion(.52f, 1, 0, 1));
        var staffs = java.util.List.of(upper, lower);
        var digit = new ScoreRestEvent(0, .04f, 80f / h, 60f / h, 0, 2, 1);
        assertTrue(OmrScoreInterpreter.pairedMeterOwnsOpeningRest(
                digit, bars, staffs, labels, gray, gray.clone(), w, h));
        assertFalse(OmrScoreInterpreter.pairedMeterOwnsOpeningRest(
                new ScoreRestEvent(0, .04f, 80f / h, 40f / h, 0, 2, 1),
                bars, staffs, labels, gray, gray.clone(), w, h));
        byte[] raw = gray.clone();
        for (int row = 155; row < 196; row++)
            java.util.Arrays.fill(raw, row * w + 69, row * w + 90, (byte) 245);
        assertFalse(OmrScoreInterpreter.pairedSharpMeterInk(labels, gray, raw, w, h, upper, lower, 60));
        assertFalse(OmrScoreInterpreter.matchingSharpBars(labels, gray, raw, w, h, upper, lower, 76));
        java.util.Arrays.fill(labels, (byte) 0);
        assertFalse(OmrScoreInterpreter.pairedSharpMeterInk(labels, gray, gray.clone(), w, h, upper, lower, 60));
    }

    private static boolean widePair(int upperOffset, int damage) {
        int w = 800, h = 300;
        var upper = new OmrScoreInterpreter.Staff(48, 112, 16);
        var lower = new OmrScoreInterpreter.Staff(176, 240, 16);
        upper.count = lower.count = 2;
        lower.index = 1;
        byte[] ink = new byte[w * h], labels = new byte[ink.length];
        java.util.Arrays.fill(ink, (byte) 250);
        for (int y : new int[]{48 + upperOffset, 192}) {
            for (int i = 0; i < 2; i++) {
                int x = 144 + i * 27, cy = y + 24 * i;
                for (int dy = -22; dy <= 22; dy++) {
                    for (int dx = -9; dx <= 9; dx++) {
                        int p = (cy + dy) * w + x + dx;
                        if (Math.abs(dx) == 3 || Math.abs(Math.abs(dy + dx * .45) - 8) <= 2) {
                            labels[p] = OmrMeasurePostProcessor.CLEF_OR_KEY;
                            ink[p] = 0;
                        }
                    }
                }
            }
        }
        for (int y : new int[] {48, 176})
            for (int dy = 0; dy < 64; dy++)
                for (int x = 207; x < 231; x++)
                    if (x >= 217 && x <= 224 || dy % 32 >= 14 && dy % 32 <= 21)
                        ink[(y + dy) * w + x] = 0;
        byte[] raw = ink.clone();
        if (damage == 1) java.util.Arrays.fill(raw, 170 * w, 209 * w, (byte) 250);
        if (damage == 2) for (int y = 176; y < 240; y++)
            java.util.Arrays.fill(raw, y * w + 207, y * w + 231, (byte) 250);
        if (damage == 3) for (int y = 30; y < 70; y++) raw[y * w + 196] = 0;
        if (damage == 4) java.util.Arrays.fill(labels, (byte) 0);
        return OmrScoreInterpreter.wideOpeningSharps(labels, ink, raw, w, h,
                new MeasureRegion(.25f, 1, 0, 1), java.util.List.of(upper, lower), java.util.List.of(), null);
    }

    @Test public void bothOrderedColumnsAndTheMeterMustBeComplete() {
        for (int upperOffset : new int[]{0, 8}) {
            assertTrue(widePair(upperOffset, 0));
            for (int damage = 1; damage <= 4; damage++) assertFalse("damage " + damage + " upper " + upperOffset, widePair(upperOffset, damage));
        }
    }


    private static int inlinePair(int count, int damage) {
        return inlinePair(count, damage, 0);
    }

    private static int inlinePair(int count, int damage, int prior) {
        return inlinePair(count, damage, prior, false);
    }

    private static int inlinePair(int count, int damage, int prior, boolean shared) {
        int w = 360, h = 300;
        var upper = new OmrScoreInterpreter.Staff(48, 112, 16);
        var lower = new OmrScoreInterpreter.Staff(176, 240, 16);
        upper.count = lower.count = 2;
        lower.index = 1;
        byte[] ink = new byte[w * h], labels = new byte[ink.length];
        java.util.Arrays.fill(ink, (byte) 250);
        if (damage != 1)
            for (int y = 48; y <= 240; y++) ink[y * w + 121] = 0;
        int[] offsets = {0, 24, -8, 16};
        for (int base : new int[]{48, 192}) {
            for (int i = 0; i < count; i++) {
                if (damage == 2 && base == 192 && i == count - 1) continue;
                int x = 144 + i * 27, cy = base + offsets[i];
                if (damage == 3 && base == 192 && i == 1) cy -= 16;
                for (int dy = -22; dy <= 22; dy++) {
                    for (int dx = -9; dx <= 9; dx++) {
                        int p = (cy + dy) * w + x + dx;
                        if (Math.abs(dx) == 3 || Math.abs(Math.abs(dy + dx * .45) - 8) <= 2) {
                            labels[p] = OmrMeasurePostProcessor.CLEF_OR_KEY;
                            ink[p] = 0;
                        }
                    }
                }
            }
        }
        byte[] raw = shared ? ink : ink.clone();
        if (damage == 4) java.util.Arrays.fill(raw, 170 * w, 209 * w, (byte) 250);
        if (damage == 5) java.util.Arrays.fill(labels, (byte) 0);
        if (damage == 6) {
            int stem = 144 + (count - 1) * 27 + 21;
            for (int row = 50; row <= 100; row++) raw[row * w + stem] = 0;
        }
        return OmrScoreInterpreter.pairedSharpChange(labels, ink, raw, w, h,
                new MeasureRegion(128f / w, 1, 0, 1), java.util.List.of(upper, lower),
                java.util.List.of(), null, java.util.List.of(), null, prior);
    }

    @Test public void unchangedPaperUsesTheSameEvidenceAsAnIdenticalCopy() {
        for (int count : new int[]{2, 3}) {
            assertEquals(count, inlinePair(count, 0, 0, true));
            assertEquals(count, inlinePair(count, 0, count, true));
            assertEquals(0, inlinePair(count, 0, -count, true));
            for (int damage = 1; damage <= 6; damage++)
                assertEquals(0, inlinePair(count, damage, 0, true));
        }
        assertEquals(0, inlinePair(1, 0, 0, true));
        assertEquals(0, inlinePair(4, 0, 0, true));
    }

    @Test public void bothCompleteColumnsMustFollowTheSameBarAndEndBeforeTheAttack() {
        for (int count : new int[]{2, 3}) {
            assertEquals(count, inlinePair(count, 0));
            assertEquals(count, inlinePair(count, 0, count));
            assertEquals(0, inlinePair(count, 0, 5 - count));
            assertEquals(0, inlinePair(count, 0, -count));
            for (int damage = 1; damage <= 6; damage++)
                assertEquals("count " + count + ", damage " + damage, 0, inlinePair(count, damage));
        }
        assertEquals(0, inlinePair(1, 0));
        assertEquals(0, inlinePair(4, 0));
    }

    @Test public void onlySmallTipsCommonToAllFourTallDigitsBelongToTheMeter() {
        int w = 800, h = 300;
        var upper = new OmrScoreInterpreter.Staff(48, 112, 16);
        var lower = new OmrScoreInterpreter.Staff(176, 240, 16);
        upper.count = lower.count = 2;
        lower.index = 1;
        byte[] page = new byte[w * h];
        java.util.Arrays.fill(page, (byte) 250);
        for (int y : new int[]{48, 112, 176, 240}) {
            for (int dy = -27; dy <= 27; dy++)
                for (int x = 202; x <= 236; x++)
                    if (x >= 219 && x <= 224 || dy >= 3 && dy <= 9)
                        page[(y + dy) * w + x] = 0;
        }
        assertTrue(OmrScoreInterpreter.tallMeterWing(232, 52, 40, 8, 7, 200, page, page, w, h, upper, lower));
        byte[] raw = page.clone();
        for (int y : new int[]{52, 116, 180, 244})
            assertTrue(OmrScoreInterpreter.tallMeterWing(232, y, 40, 8, 7, 200, page, raw, w, h, upper, lower));
        assertFalse(OmrScoreInterpreter.tallMeterWing(232, 52, 189, 18, 14, 200, page, raw, w, h, upper, lower));
        assertFalse(OmrScoreInterpreter.tallMeterWing(232, 64, 40, 8, 7, 200, page, raw, w, h, upper, lower));
        assertFalse(OmrScoreInterpreter.tallMeterWing(264, 52, 40, 8, 7, 200, page, raw, w, h, upper, lower));
        for (int y = 25; y <= 67; y++) raw[y * w + 250] = 0;
        assertFalse(OmrScoreInterpreter.tallMeterWing(232, 52, 40, 8, 7, 200, page, raw, w, h, upper, lower));
        raw = page.clone();
        java.util.Arrays.fill(raw, 211 * w, 270 * w, (byte) 250);
        assertFalse(OmrScoreInterpreter.tallMeterWing(232, 52, 40, 8, 7, 200, page, raw, w, h, upper, lower));
    }

    @Test public void soloCrossbarsNeedBothTipsAndKeyEvidence() {
        int w = 100, h = 100;
        byte[] ink = new byte[w*h], labels = new byte[w*h];
        java.util.Arrays.fill(ink, (byte) 240);
        for (int sign : new int[]{-1, 1}) {
            for (int dx = -5; dx <= 5; dx++)
                ink[(50 + sign * 8 - Math.round(dx * .42f))*w + 50 + dx] = 20;
            for (int dy = 13; dy <= 22; dy++)
                for (int dx = 2; dx <= 6; dx++) ink[(50-sign*dy)*w + 50 + sign*dx] = 110;
        }
        assertFalse(OmrScoreInterpreter.soloSharpInk(labels, ink, w, h, 50, 50, 16));
        for (int i = 0; i < ink.length; i++)
            if (ink[i] == 110) labels[i] = OmrMeasurePostProcessor.CLEF_OR_KEY;
        assertTrue(OmrScoreInterpreter.soloSharpInk(labels, ink, w, h, 50, 50, 16));
        java.util.Arrays.fill(ink, 63*w, 74*w, (byte) 240);
        assertFalse(OmrScoreInterpreter.soloSharpInk(labels, ink, w, h, 50, 50, 16));
    }

    @Test public void unlabelledCrossbarsRequireRisingInkAcrossBothSpines() {
        int w = 96, h = 96;
        byte[] ink = new byte[w*h], labels = new byte[w*h];
        java.util.Arrays.fill(ink, (byte) 240);
        for (int side : new int[]{-1, 1}) {
            for (int dy = -21; dy <= 21; dy++)
                for (int dx = 3; dx <= 5; dx++) ink[(48+dy)*w + 48 + side*dx] = 93;
            for (int dx = -7; dx <= 7; dx++)
                for (int dy = -2; dy <= 2; dy++)
                    ink[(48 + side*8 - Math.round(dx*.42f) + dy)*w + 48 + dx] = 30;
        }
        assertTrue(OmrScoreInterpreter.soloSharpInk(labels, ink, w, h, 48, 48, 16));
        for (int dy = -4; dy <= 4; dy++)
            java.util.Arrays.fill(ink, (40+dy)*w + 41, (40+dy)*w + 56, (byte) 30);
        assertFalse(OmrScoreInterpreter.soloSharpInk(labels, ink, w, h, 48, 48, 16));
    }

    @Test public void singleMaskNeedsIndependentCrossbarsAndBothSpines() {
        int w = 96;
        byte[] ink = new byte[w * w];
        java.util.Arrays.fill(ink, (byte) 245);
        for (int sign : new int[]{-1, 1}) {
            for (int dx = -7; dx <= 7; dx++) {
                int row = 48 + sign * 8 - Math.round(dx * .42f);
                for (int dy = -2; dy <= 2; dy++) ink[(row + dy)*w + 48 + dx] = 30;
            }
        }
        ink[48*w + 48] = 110;
        assertFalse(OmrScoreInterpreter.crossedSharp(ink, w, w, 48, 48, 16));
        for (int y = 28; y <= 68; y++) {
            ink[y*w + 44] = 48;
            ink[y*w + 52] = 48;
        }
        assertTrue(OmrScoreInterpreter.crossedSharp(ink, w, w, 48, 48, 16));
        ink[48*w + 48] = 33;
        assertFalse(OmrScoreInterpreter.crossedSharp(ink, w, w, 48, 48, 16));
    }
}
