// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.ArrayList;
import java.util.List;
import org.junit.Test;
import static org.junit.Assert.*;

public class OpeningDyadBeamTest {
    private static ScoreNoteEvent note(int m, float x, int step, int beam, int stem) {
        return new ScoreNoteEvent(m, x, step, 1, 2, .7f, false, 0, beam, 2, 1 - beam).withStemDirection(stem);
    }

    private static ScorePageInterpretation passage(boolean repeat) {
        var notes = new ArrayList<ScoreNoteEvent>();
        var beams = new ArrayList<ScoreBeamSource.Group>();
        var bars = new ArrayList<MeasureRegion>();
        for (int m = 0; m < 3; m++) {
            bars.add(new MeasureRegion(.32f * m, .32f * (m + 1), .1f, .9f));
            var cols = new ArrayList<ScoreBeamSource.Column>();
            for (int i = 0; i < 4; i++) {
                float x = .1f + .23f * i;
                if (i % 2 == 0) notes.add(note(m, x, 6 + m, m == 1 && i == 0 ? 1 : 0, 1));
                if (i > 0 || m == 2)
                    cols.add(new ScoreBeamSource.Column(List.of(new ScoreBeamSource.Anchor(0, notes.size()))));
                int step = (i % 2 == 0 ? 4 : 0) + m;
                if (!repeat && m == 2 && i == 3) step++;
                notes.add(note(m, x, step, m == 0 && i == 0 ? 0 : 1, -1));
            }
            beams.add(new ScoreBeamSource.Group("line" + m, cols,
                    m == 2 ? List.of(1, 1, 1) : List.of(1, 1), List.of()));
        }
        return new ScorePageInterpretation(bars, notes)
                .withBeamSource(ScoreBeamSource.capture(0, notes.size(), beams, List.of()));
    }

    @Test public void completeRailIdentifiesTheMovingMemberOfTheOpeningDyad() {
        var fixed = BeamSubdivisionConsensus.apply(passage(true));
        assertEquals(1, fixed.notes().get(1).beamCount());
        assertEquals(0, fixed.notes().get(6).beamCount());
        assertEquals(1, fixed.notes().get(6).unbeamedDurationBeats(), 0);
        var other = passage(false);
        assertSame(other, BeamSubdivisionConsensus.apply(other));
    }
}
