// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.Arrays;
import org.junit.Test;
import static org.junit.Assert.*;

public class DisplacedOpenSecondTest {
    @Test public void isolateNeighborOnlyAtConfirmedStemAndBreak() {
        int w = 110, seam = 60, top = 60;
        byte[] labels = new byte[w * 100], ink = labels.clone();
        Arrays.fill(ink,(byte)255);
        for (int y = 10; y < top; y++) {
            labels[y * w + seam] = OmrMeasurePostProcessor.STEM_OR_REST;
            ink[y * w + seam] = 60;
        }
        for (int y : new int[] {60, 61, 67, 68, 69, 70})
            Arrays.fill(labels, y * w + 44, y * w + 56, OmrMeasurePostProcessor.NOTEHEAD);
        assertEquals(67, OmrScoreInterpreter.secondSeam(labels, ink, ink.clone(), w, 40, seam, top, 15));
        var blank = ink.clone();
        Arrays.fill(blank,(byte)255);
        assertEquals(-1, OmrScoreInterpreter.secondSeam(labels, ink, blank, w, 40, seam, top, 15));
        for (int y = 62; y < 67; y++) labels[y * w + 46] = OmrMeasurePostProcessor.NOTEHEAD;
        assertEquals(-1, OmrScoreInterpreter.secondSeam(labels, ink, ink.clone(), w, 40, seam, top, 15));
    }

    @Test public void ledgerRequiresBothPhysicalRailsOnBothPlanes() {
        int w = 100;
        var raw = new byte[w * 100];
        Arrays.fill(raw, (byte) 255);
        for (int y : new int[] {45, 60}) Arrays.fill(raw, y * w + 36, y * w + 65, (byte) 150);
        var prepared = raw.clone();
        assertTrue(OmrScoreInterpreter.secondRails(prepared, raw, w, 100, 50, 60, 15));
        Arrays.fill(raw, 45 * w, 46 * w, (byte) 255);
        assertFalse(OmrScoreInterpreter.secondRails(prepared, raw, w, 100, 50, 60, 15));
        assertFalse(OmrScoreInterpreter.secondRails(prepared, prepared, w, 100, 50, 45, 15));
    }
}
