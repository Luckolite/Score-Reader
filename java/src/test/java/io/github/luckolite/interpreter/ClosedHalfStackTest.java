// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.Arrays;
import java.util.List;
import org.junit.Test;
import static org.junit.Assert.*;

public class ClosedHalfStackTest {
    private static final int W = 1500, H = 600;
    private static final List<PlayingTechniqueDetector.Staff> STAFFS = List.of(
            new PlayingTechniqueDetector.Staff(140, 220, 20, 0, 2),
            new PlayingTechniqueDetector.Staff(340, 420, 20, 1, 2));

    private static ScoreNoteEvent note(int step, int staff, int y) {
        return new ScoreNoteEvent(1, .25f, step, staff, 2, (float)y/H, false, 0, 0,
                ScoreNoteEvent.ACCIDENTAL_FROM_KEY, 2)
                .withClef(staff == 1 ? ScoreNoteEvent.CLEF_BASS : ScoreNoteEvent.CLEF_TREBLE)
                .withStemDirection(1);
    }

    private static byte[] page(boolean terminal) {
        byte[] g = new byte[W * H];
        Arrays.fill(g, (byte) 255);
        for (int top : new int[]{140, 340})
            for (int i = 0; i < 5; i++) Arrays.fill(g, (top+i*20)*W, (top+i*20+2)*W, (byte) 0);
        int x = 1200;
        for (int y : new int[]{190, 240, 410})
            for (int i = -12; i <= 12; i++) for (int j = -14; j <= 14; j++) {
                double k = j + .6 * i;
                double ellipse = i * i / 144.0 + k * k / 100.0;
                if (ellipse <= 1 && ellipse > .36) g[(y+j)*W + x+i] = 0;
            }
        for (int y = 140; y <= 420; y++) {
            if (y < 240) g[y*W+x+11] = 0;
            Arrays.fill(g, y*W+1270, y*W+1273, (byte)0);
            if (terminal) Arrays.fill(g, y*W+1278, y*W+1289, (byte)0);
        }
        return g;
    }

    @Test public void requiresIndependentHeadEvidenceAndDoubleRule() {
        var score = new ScorePageInterpretation(List.of(new MeasureRegion(.3f, .76f, .16f, .77f),
                new MeasureRegion(.775f, .875f, .16f, .77f)),
                List.of(note(2, 0, 190), note(-3, 0, 240), note(1, 1, 410)), 1,
                List.of(), List.of(), List.of(new ScoreMeterChange(0, 3, 4)));
        assertSame(score, ClosedHalfStack.apply(score, page(false), W, H, STAFFS));
        var fixed = ClosedHalfStack.apply(score, page(true), W, H, STAFFS);
        assertEquals(List.of(3, -2, 1), fixed.notes().stream().map(ScoreNoteEvent::staffStep).toList());
        assertEquals(2, fixed.measures().get(1).cadenceQuarterBeats());
    }
}
