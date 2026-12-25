// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.ArrayList;
import java.util.List;
import org.junit.Test;

import static org.junit.Assert.*;

public final class ClippedBassRunTest {
    private static ScorePageInterpretation page(boolean hole, boolean repeat, boolean crop) {
        var notes = new ArrayList<ScoreNoteEvent>();
        for (int m = 0; m < 2; m++) for (int i = 0; i < 11; i++) {
            int step = Math.min(i, 10 - i) * 2;
            int beams = i >= 2 && i <= 8 ? 2 : 0;
            float x = (i + 1.5f) / 12;
            if (m == 1 && i == 5) {
                if (hole) x += .05f;
                if (!repeat) step++;
            }
            notes.add(new ScoreNoteEvent(m, x, step, 1, 2, (crop ? .94f : .78f) - step * .035f,
                    false, 0, beams, ScoreNoteEvent.ACCIDENTAL_FROM_KEY, beams == 0 ? 1 : 0)
                    .withStemDirection(beams == 0 ? -1 : 1));
        }
        return new ScorePageInterpretation(List.of(new MeasureRegion(0, .5f, 0, 1),
                new MeasureRegion(.5f, 1, 0, 1)), notes).withMeterChanges(List.of(new ScoreMeterChange(0, 6, 8)));
    }

    @Test public void bottomEdgeLeavesAnEmptyDownbeat() {
        var score = page(false, true, true);
        var plan = GrandStaffPulseClock.resolve(score);
        assertEquals(22, plan.size());
        assertEquals(.25, plan.get(score.notes().get(0)).onset(), 0);
        assertEquals(2.75, plan.get(score.notes().get(21)).onset(), 0);
    }

    @Test public void skipInternalHoleUnrelatedContourAndUncroppedPage() {
        for (var score : List.of(page(true, true, true), page(false, false, true), page(false, true, false)))
            assertNull(GrandStaffPulseClock.resolve(score).get(score.notes().get(0)));
    }
}
