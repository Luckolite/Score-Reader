// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import static org.junit.Assert.*;
import java.util.Arrays;
import org.junit.Test;

public class LedgerSecondOwnershipTest {
    private static final int W=160,H=160;
    private final byte[] labels=new byte[W*H],image=new byte[W*H];

    private void rect(byte[] a,int x,int y,int width,int height,int color) {
        for (int j=y;j<y+height;j++) Arrays.fill(a,j*W+x,j*W+x+width,(byte)color);
    }

    private void oval(int x,int y) {
        for (int j=-8;j<=8;j++) for(int i=-11;i<=11;i++) {
            if (i*i*64+j*j*121>121*64) continue;
            int at=(y+j)*W+x+i;
            image[at]=31;
            labels[at]=OmrMeasurePostProcessor.NOTEHEAD;
        }
    }

    public LedgerSecondOwnershipTest() {
        Arrays.fill(image,(byte)241);
        rect(image,70,36,3,83,32);
        rect(image,65,46,31,3,50);
        rect(image,65,62,31,3,50);
        oval(80,36);
        oval(80,74);
        oval(60,82);
    }

    private boolean accepts(byte[] raw) {
        return OmrScoreInterpreter.bassLedgerSecond(labels,image,raw,W,H,80,36,82,16);
    }

    @Test public void bothPrintedRulesAndTheSharedShaftMustBeVisible() {
        assertTrue(accepts(image.clone()));
        var copy=image.clone();
        rect(copy,75,62,21,3,241);
        assertFalse(accepts(copy));
        copy=image.clone();
        rect(copy,70,88,3,26,241);
        assertFalse(accepts(copy));
        assertFalse(accepts(image));
    }

    @Test public void aSingleColumnDoesNotDisplaceTheLowHead() {
        rect(labels,48,73,22,18,0);
        assertFalse(accepts(image.clone()));
        assertFalse(OmrScoreInterpreter.bassLedgerSecond(labels,image,image.clone(),W,H,5,36,82,16));
    }
    @Test public void aFlatAtTheOutsideSecondCannotBeATwoSpineNatural() {
        Arrays.fill(image,(byte)245);
        Arrays.fill(labels,(byte)0);
        rect(labels,43,51,3,43,OmrMeasurePostProcessor.CLEF_OR_KEY);
        rect(image,43,51,3,43,32);
        rect(labels,50,70,5,13,OmrMeasurePostProcessor.CLEF_OR_KEY);
        rect(image,50,70,5,13,32);
        assertTrue(OmrScoreInterpreter.displacedBassFlat(labels,image,image.clone(),W,H,72,80,16));
        rect(labels,50,51,5,18,OmrMeasurePostProcessor.CLEF_OR_KEY);
        rect(image,50,51,5,18,32);
        assertFalse(OmrScoreInterpreter.displacedBassFlat(labels,image,image.clone(),W,H,72,80,16));
    }
}
