// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import org.junit.Test;
import static org.junit.Assert.*;

public final class SustainedColumnTest {
    private static final int W = 640, H = 300;
    private static ScoreNoteEvent head(int x, int y, int step, int hand, int beams) {
        return new ScoreNoteEvent(1, (x - 320) / 300f, step, hand, 2, y / (float) H,
                false, 0, beams, 2, beams == 0 ? 1 : 0);
    }

    @Test public void splitLobeCannotReattackInsideAHeldChord() {
        var staffs = List.of(new PlayingTechniqueDetector.Staff(50, 130, 20, 0, 2),
                new PlayingTechniqueDetector.Staff(180, 260, 20, 1, 2));
        var notes = new ArrayList<ScoreNoteEvent>();
        notes.add(head(343, 110, 2, 0, 2));
        notes.add(head(343, 130, 0, 0, 1));
        notes.add(head(343, 220, 4, 1, 0));
        notes.add(head(350, 80, 5, 0, 0).withStemDirection(1));
        notes.add(head(362, 220, 4, 1, 0));
        for (int x : new int[]{425, 500, 575}) notes.add(head(x, 90, 4, 0, 0).withStemDirection(1));
        var score = new ScorePageInterpretation(List.of(new MeasureRegion(.02f, .48f, .1f, .9f),
                new MeasureRegion(.5f, .96875f, .1f, .9f)), notes);
        var ink = new byte[W * H];
        Arrays.fill(ink, (byte) 255);
        for (int y : new int[]{110, 130, 220})
            for (int dy = -10; dy <= 10; dy++) for (int dx = -19; dx <= 19; dx++)
                if (dx * dx + 4 * dy * dy < 400 && (Math.abs(dx - .35 * dy) > 5 || Math.abs(dy) <= 1))
                    ink[(y + dy) * W + 350 + dx] = 0;
        var result = WholeStackGaps.apply(score, ink, W, H, staffs);
        assertEquals(7, result.notes().size());
        for (int i = 0; i < 3; i++) {
            assertEquals(4, result.notes().get(i).unbeamedDurationBeats(), 0);
            assertEquals(0, result.notes().get(i).beamCount());
        }
        assertEquals(notes.get(3), result.notes().get(3));
        for (int y = 210; y <= 230; y++) Arrays.fill(ink, y * W + 335, y * W + 366, (byte) 0);
        assertSame(score, WholeStackGaps.apply(score, ink, W, H, staffs));
    }
}
