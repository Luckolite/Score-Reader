// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import org.junit.Test;
import static org.junit.Assert.*;

public class RepeatedFigureLedgerTest {
    private static final int W = 960, H = 400;
    private static final List<PlayingTechniqueDetector.Staff> STAFFS = List.of(
            new PlayingTechniqueDetector.Staff(80, 160, 20, 0, 2),
            new PlayingTechniqueDetector.Staff(250, 330, 20, 1, 2));

    private static ScorePageInterpretation score(int shift) {
        var notes = new ArrayList<ScoreNoteEvent>();
        for (int i = 0; i < 6; i++) {
            int[] steps = {2, -1, -3, 2, -1, -4};
            int[] y = {140, 170, 194, 144, 174, 198 + shift};
            notes.add(new ScoreNoteEvent(0, .125f + i * .15f, steps[i], 0, 2, (float)y[i]/H,
                    false, 0, 1, ScoreNoteEvent.ACCIDENTAL_FROM_KEY, 0).withStemDirection(1));
        }
        return new ScorePageInterpretation(List.of(new MeasureRegion(0,1,.1f,.9f)), notes);
    }

    private static byte[] ink(int shift) {
        var g = new byte[W * H];
        Arrays.fill(g, (byte)255);
        for (int y = 184 + shift; y < 187 + shift; y++)
            Arrays.fill(g, y*W+818, y*W+862, (byte)0);
        return g;
    }

    @Test public void oneDisplacedStepRequiresBothAPrintedRuleAndMatchingStaffDrift() {
        var a = score(0);
        var fixed = RepeatedLedgerPitch.apply(a, ink(0), W, H, STAFFS);
        assertEquals(-3, fixed.notes().get(5).staffStep());
        var b = score(8);
        assertSame(b, RepeatedLedgerPitch.apply(b, ink(8), W, H, STAFFS));
        assertSame(a, RepeatedLedgerPitch.apply(a, ink(-10), W, H, STAFFS));
    }
}
