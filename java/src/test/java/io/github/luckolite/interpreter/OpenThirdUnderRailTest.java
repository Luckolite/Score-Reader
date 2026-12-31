// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.Arrays;
import org.junit.Test;
import static org.junit.Assert.*;

public final class OpenThirdUnderRailTest {
    private final byte[] image = new byte[112 * 112];

    private void block(int x, int y, int w, int h, int ink) {
        for (int i = y; i < y + h; i++)
            Arrays.fill(image, i * 112 + x, i * 112 + x + w, (byte) ink);
    }

    @Test public void bothOpeningsNeedSidewallsAndASeparateInkFloor() {
        Arrays.fill(image, (byte) 255);
        for (int y : new int[]{34, 48}) {
            block(38, y - 6, 18, 13, 60);
            block(42, y - 3, 10, 7, 255);
        }
        assertTrue(OmrScoreInterpreter.stackedOpenPockets(image, 112, 47, 34, 14));
        block(38, 44, 4, 9, 255);
        assertFalse(OmrScoreInterpreter.stackedOpenPockets(image, 112, 47, 34, 14));
        block(38, 44, 4, 9, 40);
        block(39, 37, 17, 6, 255);
        assertFalse(OmrScoreInterpreter.stackedOpenPockets(image, 112, 47, 34, 14));
    }

    @Test public void twoBandsNeedTwoUprights() {
        Arrays.fill(image, (byte) 255);
        block(30, 40, 36, 6, 40);
        block(30, 51, 36, 6, 40);
        block(30, 57, 1, 27, 211);
        assertFalse(OmrScoreInterpreter.faintPairedRails(image, 112, 30, 65, 90, 14));
        block(65, 57, 1, 27, 211);
        assertTrue(OmrScoreInterpreter.faintPairedRails(image, 112, 30, 65, 90, 14));
        block(30, 51, 36, 6, 255);
        assertFalse(OmrScoreInterpreter.faintPairedRails(image, 112, 30, 65, 90, 14));
        block(30, 46, 36, 11, 50);
        assertFalse(OmrScoreInterpreter.faintPairedRails(image, 112, 30, 65, 90, 14));
    }
}
