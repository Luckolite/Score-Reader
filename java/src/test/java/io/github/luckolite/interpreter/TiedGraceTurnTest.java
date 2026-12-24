// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.ArrayList;
import java.util.List;
import org.junit.Test;
import static org.junit.Assert.*;

public class TiedGraceTurnTest {
    private static ScoreNoteEvent event(int m, float x, int step, boolean tie, int flags) {
        return new ScoreNoteEvent(m, x, step, 0, 3, .2f, tie, 0, flags, 2, flags > 0 ? 0 : 1)
                .withStemDirection(1);
    }

    private static ScorePageInterpretation turn(boolean same) {
        var notes = new ArrayList<ScoreNoteEvent>();
        var columns = new ArrayList<ScoreBeamSource.Column>();
        for (int m = 0; m < 2; m++) {
            int step = 6 - m * 2;
            notes.add(event(m, .08f, step + 1, false, 0));
            notes.add(event(m, .21f, step, false, m));
            notes.add(event(m, .32f, step, true, 0));
            float x = .44f;
            for (int shift : new int[]{0, 1, 0, -1, same ? 0 : m}) {
                var n = event(m, x, step + shift, false, 1 + m);
                if (m == 0) {
                    columns.add(new ScoreBeamSource.Column(List.of(new ScoreBeamSource.Anchor(0, notes.size()))));
                    n = n.withArticulations(NoteOrnament.GRACE);
                }
                notes.add(n);
                x += .054f;
            }
            notes.add(event(m, .8f, step + 2, false, 0));
        }
        var beam = new ScoreBeamSource.Group("turn", columns, List.of(1, 1, 1, 1), List.of());
        return new ScorePageInterpretation(List.of(new MeasureRegion(.1f, .5f, .1f, .9f),
                new MeasureRegion(.5f, .9f, .1f, .9f)), notes)
                .withBeamSource(ScoreBeamSource.capture(0, notes.size(), List.of(beam), List.of()));
    }

    @Test public void matchCompactOrnamentsOnlyWithAClosedWrittenLine() {
        var fixed = RepeatedGraceFigure.afterTie(turn(true));
        for (int i = 12; i < 17; i++) assertTrue(ScoreNoteTiming.grace(fixed.notes().get(i)));
        assertEquals(0, fixed.notes().get(10).beamCount());
        var changed = turn(false);
        assertSame(changed, RepeatedGraceFigure.afterTie(changed));
        var shortBar = turn(true).withMeterChanges(List.of(new ScoreMeterChange(0, 3, 4)));
        assertSame(shortBar, RepeatedGraceFigure.afterTie(shortBar));
    }
}
