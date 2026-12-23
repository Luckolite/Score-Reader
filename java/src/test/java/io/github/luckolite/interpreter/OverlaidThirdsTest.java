// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.Arrays;
import java.util.List;
import org.junit.Test;
import static org.junit.Assert.*;

public class OverlaidThirdsTest {
    private static final int W = 1500, H = 600;
    private static final List<PlayingTechniqueDetector.Staff> STAFFS = List.of(
            new PlayingTechniqueDetector.Staff(140, 220, 20, 0, 2),
            new PlayingTechniqueDetector.Staff(340, 420, 20, 1, 2));

    private static ScoreNoteEvent note(int m, int step, int sign) {
        return new ScoreNoteEvent(m, .1f, step, 1, 2, (420 - 10f * step) / H, false, 1, 0,
                ScoreNoteEvent.ACCIDENTAL_FROM_KEY, sign == 1 ? 1 : 2).withStemDirection(sign);
    }

    private static byte[] image(boolean merged) {
        byte[] g = new byte[W * H];
        Arrays.fill(g, (byte)255);
        for (int x : new int[]{210, 810})
            for (int y : x == 810 && !merged ? new int[]{360} : new int[]{350, 370})
                for (int i = -9; i <= 9; i++) for (int j = -12; j <= 12; j++)
                    if (i*i / 100.0 + j*j / 144.0 <= 1) g[(y+i)*W+x+j] = 0;
        return g;
    }

    @Test public void refusesSingleHeadEvenWhenVoicesRepeat() {
        var score = new ScorePageInterpretation(List.of(new MeasureRegion(.1f, .5f, .16f, .77f),
                new MeasureRegion(.5f, .9f, .16f, .77f)), List.of(note(0, 3, -1), note(0, 5, 1),
                note(0, 7, 1), note(1, 3, -1), note(1, 6, 1)), 1, List.of(), List.of(),
                List.of(new ScoreMeterChange(0, 6, 8)));
        assertSame(score, OverlaidThirds.apply(score, image(false), W, H, STAFFS));
        var fixed = OverlaidThirds.apply(score, image(true), W, H, STAFFS);
        assertEquals(List.of(3, 5, 7, 3, 5, 7), fixed.notes().stream().map(ScoreNoteEvent::staffStep).toList());
    }
}
