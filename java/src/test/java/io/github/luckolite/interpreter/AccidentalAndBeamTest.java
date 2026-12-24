// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.Arrays;
import org.junit.Test;
import static org.junit.Assert.*;

public class AccidentalAndBeamTest {
    @Test public void apparentOpposingStemMustBelongToBothSpinesOfSharp() {
        byte[] labels = new byte[100 * 100];
        for (int y = 25; y < 65; y++) labels[y * 100 + 30] = OmrMeasurePostProcessor.CLEF_OR_KEY;
        assertFalse(PrintedSingleBeamPath.sharpShaft(labels, 100, 100, 30, 21, 16, 52, 43));
        for (int y = 25; y < 65; y++) labels[y * 100 + 39] = OmrMeasurePostProcessor.CLEF_OR_KEY;
        assertTrue(PrintedSingleBeamPath.sharpShaft(labels, 100, 100, 30, 21, 16, 52, 43));
        assertFalse(PrintedSingleBeamPath.sharpShaft(labels, 100, 100, 30, 21, 16, 80, 43));
    }

    @Test public void secondaryRailVetoesSingleInclinedBeam() {
        byte[] g = new byte[100 * 100];
        Arrays.fill(g, (byte)255);
        int[] a = {20, 76, 1}, b = {68, 64, 1};
        for (int x = 20; x <= 68; x++) {
            int y = 76 - Math.round((x - 20) * .25f);
            for (int j = 0; j < 12; j++) g[(y - j) * 100 + x] = 0;
        }
        assertTrue(PrintedSingleBeamPath.singleInclined(g, 100, 100, a, b, 16, 10));
        for (int x = 20; x <= 68; x++) {
            int y = 76 - Math.round((x - 20) * .25f);
            for (int j = 16; j < 24; j++) g[(y - j) * 100 + x] = 0;
        }
        assertFalse(PrintedSingleBeamPath.singleInclined(g, 100, 100, a, b, 16, 10));
    }
}
