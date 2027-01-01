// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.Arrays;
import java.util.List;
import org.junit.Test;
import static org.junit.Assert.*;

public class PairedNumeratorAliasTest {
    @Test public void matchingPrintedSixesOwnTheFalseHeadButNotANearbyAttack() throws Exception {
        byte[] glyph = InlineTripleMeterProofTest.signature('6', '4', true);
        byte[] image = Arrays.copyOf(glyph, glyph.length*2);
        System.arraycopy(glyph, 0, image, glyph.length, glyph.length);
        var bars = List.of(new MeasureRegion(.04f,.34f,.08f,.95f), new MeasureRegion(.42f,.97f,.08f,.95f));
        var crops = List.of(new MeterChangeDetector.Crop(126,51,154,122,54,16),
                new MeterChangeDetector.Crop(126,231,154,302,234,16));
        var head = new ScoreNoteEvent(1, .03f, 6, 0, 2, 70f/360, false, 0, 0,
                ScoreNoteEvent.ACCIDENTAL_FROM_KEY, 1);
        var next = new ScoreNoteEvent(1, .41f, 3, 0, 2, .26f, false, 0, 1);
        var bass = new ScoreNoteEvent(1, .52f, 3, 1, 2, .76f, false, 0, 1);
        assertEquals(new ScoreMeterChange(1, 6, 4), PairedNumeratorAlias.recover(head,
                List.of(head, next, bass), bars, crops, image, 320, 360));
        var near = new ScoreNoteEvent(1, .07f, 2, 0, 2, .25f, false, 0, 1);
        assertNull(PairedNumeratorAlias.recover(head, List.of(head, near, bass), bars,
                crops, image, 320, 360));
    }

    @Test public void stackedDigitsMustMatchIndependentlyAcrossStaves() {
        byte[] gray = new byte[80 * 180];
        Arrays.fill(gray, (byte)255);
        for (int y : new int[]{10, 110}) {
            for (int i = 0; i <= 4; i++) Arrays.fill(gray, (y + 12*i)*80, (y + 12*i+1)*80, (byte)0);
            for (int i = 0; i < 48; i++) {
                int left = (y+i)*80 + (y == 10 ? 33 : 35);
                Arrays.fill(gray, left, left+4, (byte)0);
                if (i > 12 && i < 24 || i > 28 && i < 42) Arrays.fill(gray, left+8, left+12, (byte)0);
            }
        }
        assertTrue(PairedNumeratorAlias.sameDigits(gray, 80, 180, 39, 10, 40, 110, 12));
        assertFalse(PairedNumeratorAlias.sameDigits(gray, 80, 180, 39, 10, 40, 140, 12));
        Arrays.fill(gray, 134*80, 158*80, (byte)255);
        assertFalse(PairedNumeratorAlias.sameDigits(gray, 80, 180, 39, 10, 40, 110, 12));
        Arrays.fill(gray, (byte)0);
        assertFalse(PairedNumeratorAlias.sameDigits(gray, 80, 180, 39, 10, 40, 110, 12));
    }

    @Test public void protectExplicitLeadingRestsAndOpeningBars() {
        var head = new ScoreNoteEvent(1, .025f, 6, 0, 2, .25f, false, 0, 0,
                ScoreNoteEvent.ACCIDENTAL_FROM_KEY, 1);
        assertTrue(PairedNumeratorAlias.candidate(head));
        assertFalse(PairedNumeratorAlias.candidate(head.withLeadingRest(.5f)));
        assertFalse(PairedNumeratorAlias.candidate(head.withBeamCount(1)));
        assertFalse(PairedNumeratorAlias.candidate(new ScoreNoteEvent(0, .025f, 6, 0, 2,
                .25f, false, 0, 0, ScoreNoteEvent.ACCIDENTAL_FROM_KEY, 1)));
    }
}
