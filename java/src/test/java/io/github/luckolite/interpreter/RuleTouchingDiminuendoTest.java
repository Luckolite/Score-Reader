// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.Arrays;
import java.util.List;
import org.junit.Test;
import static org.junit.Assert.*;

public class RuleTouchingDiminuendoTest {
    private static final int W = 700, H = 440, L = 120, R = 400;
    private static final PlayingTechniqueDetector.Staff TREBLE =
            new PlayingTechniqueDetector.Staff(40, 120, 20, 0, 2);
    private static final PlayingTechniqueDetector.Staff BASS =
            new PlayingTechniqueDetector.Staff(280, 360, 20, 1, 2);

    private static byte[] page(boolean arm, boolean brace, boolean filled) {
        byte[] ink = new byte[W * H];
        Arrays.fill(ink, (byte) 225);
        if (brace) for (int y = 40; y <= 360; y++) {
            int x = 45 - Math.round(18 * Math.abs((float) Math.cos((y - 200) * Math.PI / 108)));
            Arrays.fill(ink, y * W + x - 1, y * W + x + 2, (byte) 70);
        }
        for (int y = 280; y <= 360; y += 20)
            Arrays.fill(ink, y * W + 70, y * W + 620, (byte) 80);
        for (int x = L; x <= R; x++) {
            float t = (x - L) / (float) (R - L);
            int a = Math.round(250 + 7 * t), b = Math.round(280 - 23 * t);
            for (int y = a - 1; y <= a + 1; y++)
                ink[y * W + x] = (byte) (t < .6f ? 80 : 175);
            if (arm) for (int y = filled ? a : b - 1; y <= b + 1; y++)
                ink[y * W + x] = (byte) (t < .7f ? 80 : 175);
        }
        return ink;
    }

    private static ScoreNoteEvent note(int x, int staff) {
        return new ScoreNoteEvent(0, (x - 70) / 350f, 4, staff, 2, (80 + staff * 240) / (float) H,
                false, 0, 1, 2, 0, 1, 0, 0, staff == 0 ? 30 : 18, false, 0, false, 0, 0, 1);
    }

    private static List<ScoreDynamicChange> detect(byte[] prepared, byte[] source, int last) {
        return ScoreDynamicsDetector.detectWithEvidence(List.of(), List.of(TREBLE, BASS),
                List.of(new MeasureRegion(.1f, .6f, 0, 1)),
                List.of(note(L, 0), note(L, 1), note(250, 0), note(250, 1), note(last, 0)),
                prepared, W, H, source).changes();
    }

    @Test public void attachesBothEndsToUpperAttacksOfTheBracedPart() {
        var ink = page(true, true, false);
        var result = detect(ink, ink.clone(), R);
        assertEquals(1, result.size());
        var change = result.get(0);
        assertEquals(-1, change.direction());
        assertTrue(change.sharedStaffs());
        assertEquals(0, change.staffIndex());
        assertEquals((L - 70) / 350f, change.positionInMeasure(), .0001);
        assertEquals((R - 70) / 350f, change.endPosition(), .0001);
    }

    @Test public void rejectsMissingLowerArmFilledInteriorOrMissingAttack() {
        var ink = page(true, true, false);
        for (var bad : List.of(page(false, true, false), page(true, true, true))) {
            assertTrue(detect(ink, bad, R).isEmpty());
            assertTrue(detect(bad, ink, R).isEmpty());
        }
        var unbraced = page(true, false, false);
        assertTrue(detect(unbraced, unbraced.clone(), R).isEmpty());
        assertTrue(detect(ink, ink.clone(), R - 80).isEmpty());
    }
}
