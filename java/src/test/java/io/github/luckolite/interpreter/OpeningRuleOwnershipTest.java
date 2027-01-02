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

    @Test public void staffCrossingsCannotSplitAnUprightRuleIntoRepeatDots() {
        var ink = mirrored(true);
        assertNotNull(CaptionedRepeatEdge.find(ink, 400, 240, 288, 120, 16, true));
        for (int y = 88; y <= 152; y++) {
            Arrays.fill(ink, y * 400 + 271, y * 400 + 276, (byte) 0);
            if ((y - 88) % 16 < 4) Arrays.fill(ink, y * 400 + 260, y * 400 + 287, (byte) 0);
        }
        assertNull(CaptionedRepeatEdge.find(ink, 400, 240, 288, 120, 16, true));
    }

    @Test public void shadedPaperSeparatesTwoDotsButCannotSplitAContinuousRule() {
        var ink = mirrored(true);
        for (int i = 0; i < ink.length; i++)
            ink[i] = (byte) Math.min(145, ink[i] & 255);
        assertNotNull(CaptionedRepeatEdge.find(ink, 400, 240, 288, 120, 16, true));
        for (int y = 88; y <= 152; y++) {
            Arrays.fill(ink, y * 400 + 271, y * 400 + 276, (byte) 0);
            if ((y - 88) % 16 < 4) Arrays.fill(ink, y * 400 + 260, y * 400 + 287, (byte) 0);
        }
        assertNull(CaptionedRepeatEdge.find(ink, 400, 240, 288, 120, 16, true));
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

    private static byte[] blurredEnd(boolean dots) {
        byte[] page = new byte[400 * 240];
        Arrays.fill(page, (byte) 245);
        for (int y = 92; y <= 148; y++) {
            int offset = y * 400;
            if ((y - 92) % 14 <= 1) Arrays.fill(page, offset, offset + 303, (byte) 45);
            Arrays.fill(page, offset + 285, offset + 304, (byte) 22);
            page[offset + 291] = 121;
            if (dots && Math.abs(Math.abs(y-120)-7) <= 2)
                Arrays.fill(page, offset+270, offset+275, (byte) 20);
        }
        return page;
    }

    @Test public void blurredEndOwnsDotsAndMaskAcrossBothRails() {
        byte[] page = blurredEnd(true), peer = page.clone();
        assertTrue(PrintedRepeatGlyphs.outgoingDot(page, 400, 240, 272, 127, 14));
        assertFalse(PrintedRepeatGlyphs.outgoingDot(page, 400, 240, 258, 127, 14));
        assertFalse(PrintedRepeatGlyphs.outgoingDot(blurredEnd(false), 400, 240, 272, 127, 14));
        assertTrue(CaptionedRepeatEdge.closingMask(page, peer, 400, 240, 294, 120, 14, 288, 303, 134, 147));
        assertFalse(CaptionedRepeatEdge.closingMask(page, blurredEnd(false), 400, 240, 294, 120, 14, 288, 303, 134, 147));
        assertFalse(CaptionedRepeatEdge.closingMask(page, peer, 400, 240, 294, 120, 14, 284, 301, 134, 147));
        assertFalse(CaptionedRepeatEdge.closingMask(page, peer, 400, 240, 294, 120, 14, 293, 303, 134, 147));
    }

    @Test public void curvedFlagNeedsUpperShoulderThenOpenPocket() {
        byte[] page = new byte[400 * 240];
        Arrays.fill(page, (byte) 245);
        for (int y=90; y<146; y++) {
            Arrays.fill(page, y*400 + 100, y*400 + 103, (byte) 30);
            if (y>=112 && y<=128) Arrays.fill(page, y*400+112, y*400+115, (byte) 35);
        }
        assertFalse(ChordAccidentalEvidence.openingHook(page,400,240,101,101,90,146,16));
        for (int y=102; y<=108; y++) Arrays.fill(page, y*400+101, y*400+109, (byte) 35);
        assertTrue(ChordAccidentalEvidence.openingHook(page,400,240,101,101,90,146,16));
        for (int y=112; y<=128; y++) Arrays.fill(page, y*400+101, y*400+115, (byte) 35);
        assertFalse(ChordAccidentalEvidence.openingHook(page,400,240,101,101,90,146,16));
    }

    @Test public void lowerChordRailNeedsExactlyOneBroadBand() {
        byte[] page = new byte[400*240];
        Arrays.fill(page, (byte)255);
        for (int y=153; y<=160; y++) Arrays.fill(page,y*400+101,y*400+144,(byte)10);
        assertEquals(40.5f,StemAttachmentEvidence.oneRail(page,400,102,142,116,116,16,true),.01f);
        assertEquals(0,StemAttachmentEvidence.oneRail(page,400,102,142,116,116,16,false),0);
        for (int y=138; y<=144; y++) Arrays.fill(page,y*400+101,y*400+144,(byte)10);
        assertEquals(0,StemAttachmentEvidence.oneRail(page,400,102,142,116,116,16,true),0);
    }


    @Test public void narrowBodyBesideARepeatStillNeedsBothDotsAndTheRail() {
        var ink = raster(true);
        assertTrue(CaptionedRepeatEdge.ownsQuarterRest(ink, ink.clone(), 400, 240, 111, 120, 120, 47, 16));
        assertFalse(CaptionedRepeatEdge.ownsQuarterRest(ink, raster(false), 400, 240, 111, 120, 120, 47, 16));
        assertFalse(CaptionedRepeatEdge.ownsQuarterRest(ink, ink.clone(), 400, 240, 111, 120, 120, 28, 16));
    }
}
