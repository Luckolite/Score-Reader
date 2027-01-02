// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.Arrays;
import org.junit.Test;
import static org.junit.Assert.*;

public class PrintedPitchFrameTest {
    private static final int WIDTH = 1100, HEIGHT = 400;
    private final byte[] raw = new byte[WIDTH * HEIGHT];

    private OmrScoreInterpreter.Staff staff() {
        var s = new OmrScoreInterpreter.Staff(100, 180, 20);
        s.count = 2;
        s.printedSlope = true;
        Arrays.fill(raw, (byte) 240);
        for (int y = 120; y <= 200; y += 20) line(y, 80, 1050);
        return s;
    }

    private void line(int y, int start, int end) {
        Arrays.fill(raw, y * WIDTH + start, y * WIDTH + end, (byte) 95);
    }

    @Test public void restoresBottomRuleWithoutChangingSymbolOwnership() {
        var s = staff();
        line(100, 690, 800);
        assertTrue(OpeningStaffRecovery.lowerPrintedPitchFrame(s, raw, WIDTH, HEIGHT));
        assertEquals(200, s.pitchBottom, .01);
        assertEquals(200, s.pitchTrack.at(700)[0], .01);
        assertEquals(180, s.bottom, .01);
        assertFalse(OpeningStaffRecovery.lowerPrintedPitchFrame(s, raw, WIDTH, HEIGHT));
    }

    @Test public void competingLineOrUnconfirmedOuterRuleBlocksShift() {
        var s = staff();
        line(100, 80, 1050);
        assertFalse(OpeningStaffRecovery.lowerPrintedPitchFrame(s, raw, WIDTH, HEIGHT));
        s = staff();
        Arrays.fill(raw, 200 * WIDTH + 500, 201 * WIDTH, (byte) 240);
        assertFalse(OpeningStaffRecovery.lowerPrintedPitchFrame(s, raw, WIDTH, HEIGHT));
        s = staff();
        for (int y = 188; y <= 212; y++) line(y, 80, 1050);
        assertFalse(OpeningStaffRecovery.lowerPrintedPitchFrame(s, raw, WIDTH, HEIGHT));
    }

    @Test public void preservesVerifiedOrCurvedGeometry() {
        var s = staff();
        s.printedPhase = true;
        assertFalse(OpeningStaffRecovery.lowerPrintedPitchFrame(s, raw, WIDTH, HEIGHT));
        s = staff();
        s.pitchSlope = .02f;
        assertFalse(OpeningStaffRecovery.lowerPrintedPitchFrame(s, raw, WIDTH, HEIGHT));
    }
}
