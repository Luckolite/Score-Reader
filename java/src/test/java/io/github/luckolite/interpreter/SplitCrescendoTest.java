// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.Arrays;
import java.util.List;
import org.junit.Test;
import static org.junit.Assert.*;

public class SplitCrescendoTest {
    private static final int W = 700, H = 440, L = 110, R = 550, JOIN = 300, END = 500;
    private static final PlayingTechniqueDetector.Staff TREBLE =
            new PlayingTechniqueDetector.Staff(40, 120, 20, 0, 2);
    private static final PlayingTechniqueDetector.Staff BASS =
            new PlayingTechniqueDetector.Staff(280, 360, 20, 1, 2);
    private final int[] upper = new int[END - L + 1], lower = new int[upper.length];
    private final byte[] ink = new byte[W * H];

    public SplitCrescendoTest() {
        Arrays.fill(ink, (byte) 225);
        for (int y = 40; y <= 360; y++) {
            int cx = 45 - Math.round(18 * Math.abs((float) Math.cos((y - 200) * Math.PI / 108)));
            Arrays.fill(ink, y * W + cx - 1, y * W + cx + 2, (byte) 70);
        }
        for (int x = L; x <= R; x++) {
            float t = (x - L) / (float) (R - L);
            int a = Math.round(210 - 40 * t), b = Math.round(210 - 6 * t);
            if (x <= END) {
                upper[x - L] = a - 1;
                lower[x - L] = (x <= JOIN ? b : a) + 1;
            }
            for (int dy = -1; dy <= 1; dy++) {
                ink[(a + dy) * W + x] = (byte) (x > END && x <= END + 5 ? 160 : 90);
                ink[(b + dy) * W + x] = (byte) (x > JOIN && x <= JOIN + 5 ? 160 : 90);
            }
        }
    }

    private static ScoreNoteEvent note(int x, int staff) {
        return new ScoreNoteEvent(0, (x - 70) / 630f, 4, staff, 2, (80 + staff * 240) / (float) H,
                false, 0, 1, 2, 0, 1, 0, 0, staff == 0 ? 30 : 18, false, 0, false, 0, 0, 1);
    }

    @Test public void fragmentRecoveryUsesBothHandsAndBothAttackColumns() {
        var result = ScoreDynamicsDetector.detectWithEvidence(List.of(), List.of(TREBLE, BASS),
                List.of(new MeasureRegion(.1f, 1, 0, 1)),
                List.of(note(L, 0), note(L, 1), note(300, 0), note(340, 1), note(R, 0), note(R, 1)),
                ink, W, H, ink.clone()).changes();
        assertEquals(1, result.size());
        assertTrue(result.get(0).sharedStaffs());
        assertEquals(1, result.get(0).direction());
        assertEquals((L - 70) / 630f, result.get(0).positionInMeasure(), .0001);
        assertEquals((R - 70) / 630f, result.get(0).endPosition(), .0001);
    }

    @Test public void refusesMissingArmAndFilledAperture() {
        var shape = ShadedHairpinFragments.splitCrescendo(TREBLE, L, upper, lower, ink, ink.clone(), W, H);
        assertNotNull(shape);
        assertEquals(L, shape.left());
        assertEquals(R, shape.right());
        for (int tone : new int[]{225, 70}) {
            var bad = ink.clone();
            for (int y = tone == 225 ? 201 : 180; y <= 210; y++)
                Arrays.fill(bad, y * W + 360, y * W + 480, (byte) tone);
            assertNull(ShadedHairpinFragments.splitCrescendo(TREBLE, L, upper, lower, ink, bad, W, H));
            assertNull(ShadedHairpinFragments.splitCrescendo(TREBLE, L, upper, lower, bad, ink, W, H));
        }
        assertNull(ShadedHairpinFragments.splitCrescendo(BASS, L, upper, lower, ink, ink.clone(), W, H));
        assertNull(ShadedHairpinFragments.splitCrescendo(TREBLE, L, upper, lower, ink, ink, W, H));
    }
}
