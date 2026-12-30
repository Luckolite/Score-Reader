// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.Arrays;
import org.junit.Test;
import static org.junit.Assert.*;

public final class OpeningRuleOwnershipTest {
    private static byte[] raster(boolean dots) {
        byte[] pixels = new byte[400 * 240];
        Arrays.fill(pixels, (byte) 255);
        for (int y = 87; y <= 153; y++) {
            if ((y - 88) % 16 == 0 || (y - 89) % 16 == 0)
                Arrays.fill(pixels, y * 400, y * 400 + 400, (byte) 0);
            Arrays.fill(pixels, y * 400 + 98, y * 400 + 108, (byte) 0);
            Arrays.fill(pixels, y * 400 + 115, y * 400 + 118, (byte) 0);
            if (dots && Math.abs(Math.abs(y - 120) - 8) <= 2)
                Arrays.fill(pixels, y * 400 + 124, y * 400 + 129, (byte) 0);
        }
        return pixels;
    }

    @Test public void stackedFragmentMustLieInsideThePrintedHeavyRule() {
        var ink = raster(true);
        var source = ink.clone();
        assertTrue(CaptionedRepeatEdge.heavyOpening(ink, source, 400, 240, 111, 120, 16, 97, 109, 89, 150));
        assertTrue(CaptionedRepeatEdge.heavyOpening(ink, source, 400, 240, 111, 120, 16, 99, 105, 124, 131));
        assertFalse(CaptionedRepeatEdge.heavyOpening(ink, source, 400, 240, 111, 120, 16, 102, 117, 124, 131));
        assertFalse(CaptionedRepeatEdge.heavyOpening(ink, source, 400, 240, 111, 120, 16, 91, 105, 124, 131));
    }

    @Test public void bothIndependentLayersNeedTheRepeatDots() {
        var ink = raster(true);
        assertFalse(CaptionedRepeatEdge.heavyOpening(ink, ink, 400, 240, 111, 120, 16, 98, 108, 90, 110));
        assertFalse(CaptionedRepeatEdge.heavyOpening(ink, raster(false), 400, 240, 111, 120, 16, 98, 108, 90, 110));
    }

    @Test public void shiftedClosingRuleOwnsOnlyItsHeavyInkOnBothPlanes() {
        var ink = mirrored(true);
        var source = ink.clone();
        assertTrue(CaptionedRepeatEdge.heavyOpening(ink, source, 400, 240, 273, 120, 16, 292, 302, 93, 107));
        assertTrue(CaptionedRepeatEdge.heavyOpening(ink, source, 400, 240, 273, 120, 16, 292, 303, 119, 145));
        assertFalse(CaptionedRepeatEdge.heavyOpening(ink, mirrored(false), 400, 240, 273, 120, 16, 292, 302, 93, 107));
        assertFalse(CaptionedRepeatEdge.heavyOpening(ink, source, 400, 240, 273, 120, 16, 291, 308, 119, 145));
    }

    private static byte[] mirrored(boolean dots) {
        var input = raster(dots);
        var output = new byte[input.length];
        for (int i = 0; i < input.length; i++) output[i] = input[i + 399 - 2 * (i % 400)];
        return output;
    }

    @Test public void repeatDotsOwnTheThinRailButNotAnAdjacentQuarterRest() {
        var ink = raster(true);
        var source = ink.clone();
        assertTrue(CaptionedRepeatEdge.ownsQuarterRest(ink, source, 400, 240, 111, 120, 120, 52, 16));
        assertFalse(CaptionedRepeatEdge.ownsQuarterRest(ink, raster(false), 400, 240, 111, 120, 120, 52, 16));
        assertFalse(CaptionedRepeatEdge.ownsQuarterRest(ink, source, 400, 240, 111, 139, 120, 52, 16));
        assertFalse(CaptionedRepeatEdge.ownsQuarterRest(ink, source, 400, 240, 111, 120, 135, 52, 16));
        assertFalse(CaptionedRepeatEdge.ownsQuarterRest(ink, ink, 400, 240, 111, 120, 120, 52, 16));
    }

    private static byte[] leaningClosingRule(boolean dots) {
        byte[] flat = mirrored(dots), result = flat.clone();
        for (int y = 87; y <= 153; y++) {
            int shift = Math.round((y - 120) * .04f);
            System.arraycopy(flat, y * 400 + 260, result, y * 400 + 260 + shift, 60);
        }
        return result;
    }

    @Test public void closingRepeatFollowsTheHeavyRailNearItsFoot() {
        var a = leaningClosingRule(true);
        assertFalse(CaptionedRepeatEdge.heavyOpening(mirrored(true), mirrored(true),
                400, 240, 304, 120, 16, 294, 305, 138, 149));
        assertTrue(CaptionedRepeatEdge.heavyOpening(a, a.clone(), 400, 240, 304, 120, 16, 294, 305, 138, 149));
        assertFalse(CaptionedRepeatEdge.heavyOpening(a, leaningClosingRule(false), 400, 240,
                298, 120, 16, 294, 305, 138, 149));
        assertFalse(CaptionedRepeatEdge.heavyOpening(a, a.clone(), 400, 240,
                298, 120, 16, 300, 313, 138, 149));
    }

    @Test public void tallClosingMaskNeedsBothEndsOnTheSameRule() {
        var page = leaningClosingRule(true);
        assertTrue(CaptionedRepeatEdge.heavyOpening(page, page.clone(), 400, 240,
                310, 120, 16, 293, 305, 124, 151));
        assertFalse(CaptionedRepeatEdge.heavyOpening(page, leaningClosingRule(false),
                400, 240, 310, 120, 16, 293, 305, 124, 151));
        assertFalse(CaptionedRepeatEdge.heavyOpening(page, page.clone(), 400, 240,
                310, 120, 16, 292, 305, 98, 127));
        assertFalse(CaptionedRepeatEdge.heavyOpening(page, page.clone(), 400, 240,
                310, 120, 16, 292, 309, 120, 149));
    }
}
