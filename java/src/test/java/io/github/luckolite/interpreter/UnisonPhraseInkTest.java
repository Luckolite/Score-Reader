// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import org.junit.Test;
import static org.junit.Assert.*;

public class UnisonPhraseInkTest {
    private static final int W = 500, H = 600;
    private static final List<PlayingTechniqueDetector.Staff> STAFFS = List.of(
            new PlayingTechniqueDetector.Staff(100, 180, 20, 0, 3),
            new PlayingTechniqueDetector.Staff(260, 340, 20, 1, 3),
            new PlayingTechniqueDetector.Staff(420, 500, 20, 2, 3));

    private static ScorePageInterpretation phrase(boolean conflict) {
        var heads = new ArrayList<ScoreNoteEvent>();
        for (int staff = 0; staff < 2; staff++) {
            int[] beams = staff == 0 ? new int[]{1, 1, 1, 2, 1, 0} : new int[]{1, 1, 2, 2, 2, 0};
            for (int i = 0; i < beams.length; i++) {
                int step = conflict && i == 1 ? staff : 0;
                heads.add(new ScoreNoteEvent(0, .125f * (i+1), step, staff, 3, (180+160*staff)/(float)H,
                        false, 0, beams[i], ScoreNoteEvent.ACCIDENTAL_FROM_KEY, i < 5 ? 0 : staff == 0 ? 4 : 1)
                        .withStemDirection(i == 5 && staff == 0 ? 0 : 1));
            }
        }
        return new ScorePageInterpretation(List.of(new MeasureRegion(.1f, .9f, .05f, .95f)), heads, 1,
                List.of(), List.of(), List.of(new ScoreMeterChange(0, 4, 4)), List.of());
    }

    private static byte[] ink(boolean filled) {
        byte[] g = new byte[W*H];
        Arrays.fill(g, (byte)255);
        for (int y : new int[]{180,340}) {
            for (int j = -9; j <= 9; j++)
                for (int x = -13; x <= 13; x++)
                    if (Math.abs(x) >= 9 || Math.abs(j) >= 7 || filled && y == 340)
                        g[(y+j)*W+350+x] = 0;
            for (int j = 0; j < 60; j++) g[(y-j)*W+361] = 0;
        }
        return g;
    }

    @Test public void bothHollowHeadsAndStemsCloseTheBar() {
        var q = UnisonPhraseInk.apply(phrase(false), null, ink(false), W, H, STAFFS);
        for (int base : new int[]{0,6}) {
            assertEquals(2, q.notes().get(base+5).unbeamedDurationBeats(), 0);
            assertEquals(1, q.notes().get(base+2).beamCount());
            assertEquals(2, q.notes().get(base+4).beamCount());
        }
    }

    @Test public void independentLinesAndFilledHeadsAbstain() {
        var p = phrase(false);
        assertSame(p, UnisonPhraseInk.apply(p, null, ink(true), W, H, STAFFS));
        var q = phrase(true);
        assertSame(q, UnisonPhraseInk.apply(q, null, ink(false), W, H, STAFFS));
    }
}
