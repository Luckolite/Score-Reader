// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.Arrays;
import org.junit.Test;
import static org.junit.Assert.*;

public class SharpCrossbarInkTest {
    @Test public void requiresBothSpinesAndBothBarsInTheSourceAndDecoder() {
        byte[] ink = new byte[80 * 80], labels = new byte[ink.length];
        Arrays.fill(ink, (byte) 255);
        for (int y = 15; y <= 65; y++) {
            for (int x = 30; x <= 50; x++) {
                int dx = Math.abs(x - 40), dy = Math.abs(y - 40);
                if (dx >= 4 && dx <= 6 || dy >= 6 && dy <= 12) {
                    ink[y * 80 + x] = 0;
                    labels[y * 80 + x] = OmrMeasurePostProcessor.CLEF_OR_KEY;
                }
            }
        }
        assertTrue(OmrScoreInterpreter.crossbarInk(labels, ink, ink.clone(), 80, 80, 40, 40, 20));
        assertFalse(OmrScoreInterpreter.crossbarInk(new byte[ink.length], ink, ink, 80, 80, 40, 40, 20));
        byte[] oneSpine = ink.clone(), oneBar = ink.clone();
        for (int y = 15; y <= 65; y++) Arrays.fill(oneSpine, y*80+44, y*80+47, (byte) 255);
        for (int y = 46; y <= 52; y++) Arrays.fill(oneBar, y*80+30, y*80+51, (byte) 255);
        assertFalse(OmrScoreInterpreter.crossbarInk(labels, ink, oneSpine, 80, 80, 40, 40, 20));
        assertFalse(OmrScoreInterpreter.crossbarInk(labels, oneBar, ink, 80, 80, 40, 40, 20));
    }
}
