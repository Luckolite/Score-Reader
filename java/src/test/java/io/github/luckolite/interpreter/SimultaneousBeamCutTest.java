// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import static org.junit.Assert.assertEquals;

import java.util.Arrays;
import org.junit.Test;

public final class SimultaneousBeamCutTest {
    private static final int WIDTH = 720;
    private static final int HEIGHT = 570;
    private static final int CUT = 160;


    @Test public void twoBeamsRejectTheInteriorShaft() {
        assertEquals(3, count(6, false, true));
    }

    @Test public void oneBeamOrThinRulesDoNotEstablishContinuity() {
        assertEquals(4, count(0, false, true));
        assertEquals(4, count(2, false, true));
    }

    @Test public void unaccountedPeerDividerWins() {
        assertEquals(4, count(6, true, true));
    }

    @Test public void missingShaftEvidenceKeepsTheCut() {
        assertEquals(4, count(6, false, false));
    }

    private static int count(int otherThickness, boolean peer, boolean stem) {
        byte[] labels = new byte[WIDTH * HEIGHT];
        byte[] source = new byte[labels.length];
        Arrays.fill(source, (byte) 255);
        int[] bars = {60, 260, 460, 660};
        for (int top : new int[] {50, 165, 280, 395}) {
            for (int rule = 0; rule < 5; rule++) {
                int row = (top + rule * 12) * WIDTH;
                Arrays.fill(labels, row + 60, row + 661, OmrMeasurePostProcessor.STAFF);
                Arrays.fill(source, row + 60, row + 661, (byte) 0);
            }
            for (int x : bars)
                for (int y = top; y <= top + 48; y++)
                    labels[y * WIDTH + x] = OmrMeasurePostProcessor.STEM_OR_REST;
        }
        for (int x : bars)
            for (int y = 50; y <= 443; y++) source[y * WIDTH + x] = 0;
        if (peer) for (int y = 50; y <= 98; y++) source[y * WIDTH + CUT] = 0;
        for (int top : new int[] {165, 280}) {
            int thickness = top == 165 ? 6 : otherThickness;
            for (int y = top - 2; y < top - 2 + thickness; y++) {
                int p = y * WIDTH + CUT;
                Arrays.fill(labels, p - 30, p + 31, OmrMeasurePostProcessor.SYMBOL);
                Arrays.fill(source, p - 30, p + 31, (byte) 0);
            }
        }
        for (int y = 169; y <= 213; y++)
            if (stem || y >= 183) source[y * WIDTH + CUT] = 0;
        byte[] prepared = source.clone();
        for (int y = 169; y <= 215; y++) {
            Arrays.fill(labels, y * WIDTH + CUT - 1, y * WIDTH + CUT + 2,
                    OmrMeasurePostProcessor.STEM_OR_REST);
            Arrays.fill(prepared, y * WIDTH + CUT - 1, y * WIDTH + CUT + 2, (byte) 0);
        }
        return OmrMeasurePostProcessor.detectSystems(
                labels, prepared, source, WIDTH, HEIGHT, null).measures(labels, null).size();
    }
}
