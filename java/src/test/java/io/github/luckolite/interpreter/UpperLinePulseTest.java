// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.ArrayList;
import java.util.List;
import org.junit.Test;
import static org.junit.Assert.*;

public class UpperLinePulseTest {
    private static ScoreNoteEvent n(float x, int step, int stem, int beams, int dots) {
        return new ScoreNoteEvent(0, x, step, 0, 2, .35f - .01f * step, false, dots,
                beams, ScoreNoteEvent.ACCIDENTAL_FROM_KEY, beams == 0 ? 1 : 0).withStemDirection(stem);
    }

    @Test public void bothVoicesMustCloseAboveTheSustainedBass() {
        for (int control = 0; control < 5; control++) {
            var row = new ArrayList<ScoreNoteEvent>();
            row.add(new ScoreNoteEvent(0, .09f, 4, 1, 2, .75f, false, control == 1 ? 0 : 1, 0,
                    ScoreNoteEvent.ACCIDENTAL_FROM_KEY, 2));
            for (int i = 0; i < 2; i++) {
                float x = .09f + i * .47f;
                row.add(n(x, 10, 1, 1, control == 2 ? 0 : 1));
                row.add(n(x, 1, -1, 0, 0));
                row.add(n(x, 4, -1, 0, 0));
                row.add(n(x + .18f, 12, 1, 2, 0));
                row.add(n(x + .30f, control == 3 ? 7 : 11, 1, 1, 0));
                row.add(n(x + .30f, 3, -1, 1, 0));
                row.add(n(x + .30f, 5, -1, 1, 0));
                if (i == 0) row.add(n(x + .27f, control == 4 ? 0 : 2, 1, 0, 0));
            }
            var plan = OffbeatChordPulse.resolve(row, List.of());
            if (control == 0) {
                assertEquals(15, plan.size());
                assertEquals(1, plan.get(row.get(8)).onset(), .0001);
                assertEquals(.5, plan.get(row.get(8)).duration(), .0001);
            } else assertNull(plan);
        }
    }
}
