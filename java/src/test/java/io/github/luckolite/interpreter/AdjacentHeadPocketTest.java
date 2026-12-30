// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import static org.junit.Assert.*;
import java.util.Arrays;
import org.junit.Test;

public class AdjacentHeadPocketTest {
    private static final int W=120, H=120;
    private final byte[] labels = new byte[W*H];
    private final byte[] gray = new byte[W*H];

    @Test public void aSignAndHeadMustBothOwnThePalePocket() {
        for (int y=39; y<58; y++) Arrays.fill(labels,y*W+40,y*W+45,OmrMeasurePostProcessor.CLEF_OR_KEY);
        assertFalse(FadedNoteheadRecovery.accidentalPocket(labels,W,H,40,52,59,12));
        for (int y=39; y<48; y++) Arrays.fill(labels,y*W+54,y*W+65,OmrMeasurePostProcessor.NOTEHEAD);
        assertTrue(FadedNoteheadRecovery.accidentalPocket(labels,W,H,40,52,59,12));
        for (int y=39; y<58; y++) Arrays.fill(labels,y*W+40,y*W+45,(byte)0);
        assertFalse(FadedNoteheadRecovery.accidentalPocket(labels,W,H,40,52,59,12));
    }

    @Test public void shortRailOrMissingInkCannotOwnAnInteriorFragment() {
        Arrays.fill(gray,(byte)255);
        for (int y : new int[]{54,55,56,64,65,66}) {
            Arrays.fill(labels,y*W+37,y*W+83,OmrMeasurePostProcessor.SYMBOL);
            if (y<60) Arrays.fill(gray,y*W+37,y*W+83,(byte)0);
        }
        assertFalse(OmrScoreInterpreter.pairedRailFragment(labels,gray,W,H,60,60,12));
        for (int y=64; y<=66; y++) Arrays.fill(gray,y*W+37,y*W+83,(byte)0);
        assertTrue(OmrScoreInterpreter.pairedRailFragment(labels,gray,W,H,60,60,12));
        for (int y=64; y<=66; y++) Arrays.fill(labels,y*W+37,y*W+62,(byte)0);
        assertFalse(OmrScoreInterpreter.pairedRailFragment(labels,gray,W,H,60,60,12));
    }
}
