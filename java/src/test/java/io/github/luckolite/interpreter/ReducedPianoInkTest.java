// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import static org.junit.Assert.*;
import java.util.Arrays;
import org.junit.Test;

public class ReducedPianoInkTest {
    private final byte[] gray=new byte[80*80];
    private final byte[] labels=new byte[80*80];
    public ReducedPianoInkTest() { Arrays.fill(gray,(byte)244); }

    private void rect(byte[] dst,int x,int y,int w,int h,int shade) {
        for (int row=y;row<y+h;row++) Arrays.fill(dst,80*row+x,80*row+x+w,(byte)shade);
    }

    @Test public void pairedBarsNeedAKeyMaskAndTwoIndependentDarkBands() {
        rect(gray,36,26,2,29,64);
        rect(gray,42,26,2,29,64);
        rect(gray,34,32,13,4,46);
        rect(gray,34,44,13,4,46);
        assertFalse(PairedPulseEvidence.smallSharp(labels,gray,gray.clone(),80,80,40,40,12));
        rect(labels,35,26,10,28,OmrMeasurePostProcessor.CLEF_OR_KEY);
        assertTrue(PairedPulseEvidence.smallSharp(labels,gray,gray.clone(),80,80,40,40,12));
        var raw=gray.clone();
        rect(raw,34,44,13,4,250);
        assertFalse(PairedPulseEvidence.smallSharp(labels,gray,raw,80,80,40,40,12));
    }

    @Test public void ruleAndPartialStemCannotFillAChord() {
        rect(gray,31,39,19,3,43);
        rect(gray,34,18,2,25,43);
        var raw=gray.clone();
        rect(gray,34,36,13,9,43);
        assertFalse(PrintedReleaseRecovery.filledGrip(gray,raw,80,80,40,40,12));
        assertTrue(PrintedReleaseRecovery.filledGrip(gray,gray.clone(),80,80,40,40,12));
        assertFalse(PrintedReleaseRecovery.filledGrip(gray,raw,80,80,1,40,12));
    }

    @Test public void printedFlagsAreDistinctFromHeadInk() {
        rect(gray,35,34,8,6,50);
        rect(gray,42,38,2,14,50);
        assertTrue(PairedPulseEvidence.shortRestInk(labels,gray,gray.clone(),80,80,40,40,12,false));
        assertFalse(PairedPulseEvidence.shortRestInk(labels,gray,gray.clone(),80,80,40,40,12,true));
        rect(gray,34,44,10,6,50);
        assertTrue(PairedPulseEvidence.shortRestInk(labels,gray,gray.clone(),80,80,40,40,12,true));
        rect(labels,35,43,10,7,OmrMeasurePostProcessor.NOTEHEAD);
        assertFalse(PairedPulseEvidence.shortRestInk(labels,gray,gray.clone(),80,80,40,40,12,true));
    }
    @Test public void twoDotsRequireWhitePaperBetweenThem() {
        rect(gray,33,38,5,5,45);
        assertFalse(PairedPulseEvidence.pairedDots(gray,80,80,20,40,12));
        rect(gray,43,38,5,5,45);
        assertTrue(PairedPulseEvidence.pairedDots(gray,80,80,20,40,12));
        rect(gray,38,38,5,5,45);
        assertFalse(PairedPulseEvidence.pairedDots(gray,80,80,20,40,12));
    }
}
